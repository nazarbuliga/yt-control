#!/usr/bin/env python3
"""Train a lightweight logistic-regression video classifier on top of E5 embeddings.

Reads video_cache.csv (columns: title, channel, allow), encodes each entry as
"passage: <title> | <channel>" (with whitespace normalization and empty-channel
handling), extracts L2-normalized mean-pooled embeddings, evaluates a
scikit-learn LogisticRegression model, and writes classifier_weights.json for
on-device Android inference.
"""

from __future__ import annotations

import argparse
import json
import re
from pathlib import Path
from typing import Iterable

import numpy as np
import pandas as pd
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, classification_report, roc_auc_score
from sklearn.model_selection import train_test_split

DEFAULT_MODEL_ID = "intfloat/multilingual-e5-small"
DEFAULT_ARTIFACTS_DIR = Path(__file__).resolve().parent / "artifacts"
DEFAULT_THRESHOLD_ALLOW = 0.80
DEFAULT_THRESHOLD_BLOCK = 0.20
DEFAULT_MAX_LENGTH = 128

_WHITESPACE_RE = re.compile(r"\s+")
_TRUE_VALUES = {"true", "1", "yes", "y", "t"}
_FALSE_VALUES = {"false", "0", "no", "n", "f"}


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Train LogisticRegression on E5 embeddings from video_cache.csv."
    )
    parser.add_argument(
        "--csv",
        type=Path,
        default=Path("video_cache.csv"),
        help="Path to video_cache.csv with columns: title, channel, allow (default: video_cache.csv)",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=DEFAULT_ARTIFACTS_DIR / "classifier_weights.json",
        help="Output path for classifier_weights.json (default: ml/artifacts/classifier_weights.json)",
    )
    parser.add_argument(
        "--backend",
        choices=("auto", "onnx", "sentence-transformers", "transformers"),
        default="auto",
        help=(
            "Embedding backend: 'auto' tries sentence-transformers then transformers; "
            "'onnx' uses quantized ONNX + tokenizer.json (default: auto)"
        ),
    )
    parser.add_argument(
        "--model-id",
        default=DEFAULT_MODEL_ID,
        help=f"Model ID for sentence-transformers/transformers backend (default: {DEFAULT_MODEL_ID})",
    )
    parser.add_argument(
        "--model-path",
        type=Path,
        default=DEFAULT_ARTIFACTS_DIR / "model_quantized.onnx",
        help="Path to model_quantized.onnx for --backend onnx (default: ml/artifacts/model_quantized.onnx)",
    )
    parser.add_argument(
        "--tokenizer-path",
        type=Path,
        default=DEFAULT_ARTIFACTS_DIR / "tokenizer.json",
        help="Path to tokenizer.json for --backend onnx (default: ml/artifacts/tokenizer.json)",
    )
    parser.add_argument(
        "--max-length",
        type=int,
        default=DEFAULT_MAX_LENGTH,
        help=f"Max token sequence length (default: {DEFAULT_MAX_LENGTH})",
    )
    parser.add_argument(
        "--batch-size",
        type=int,
        default=32,
        help="Embedding batch size (default: 32)",
    )
    parser.add_argument(
        "--test-size",
        type=float,
        default=0.2,
        help="Fraction of samples reserved for evaluation split (default: 0.2)",
    )
    parser.add_argument(
        "--random-state",
        type=int,
        default=42,
        help="Random seed for split and LogisticRegression (default: 42)",
    )
    parser.add_argument(
        "--c",
        type=float,
        default=1.0,
        help="Inverse regularization strength C for LogisticRegression (default: 1.0)",
    )
    parser.add_argument(
        "--class-weight",
        choices=("none", "balanced"),
        default="none",
        help="Class weighting for LogisticRegression (default: none)",
    )
    parser.add_argument(
        "--threshold-allow",
        type=float,
        default=DEFAULT_THRESHOLD_ALLOW,
        help=f"Allow probability threshold saved to JSON (default: {DEFAULT_THRESHOLD_ALLOW})",
    )
    parser.add_argument(
        "--threshold-block",
        type=float,
        default=DEFAULT_THRESHOLD_BLOCK,
        help=f"Block probability threshold saved to JSON (default: {DEFAULT_THRESHOLD_BLOCK})",
    )
    parser.add_argument(
        "--refit-full",
        action="store_true",
        help="After reporting test metrics, refit LogisticRegression on 100%% of rows before saving.",
    )
    return parser.parse_args()


def normalize_text(value: object) -> str:
    if value is None or (isinstance(value, float) and np.isnan(value)):
        return ""
    return _WHITESPACE_RE.sub(" ", str(value)).strip()


def format_passage_text(title: object, channel: object) -> str:
    title_norm = normalize_text(title)
    channel_norm = normalize_text(channel)
    if channel_norm:
        return f"passage: {title_norm} | {channel_norm}"
    return f"passage: {title_norm}"


def parse_allow_label(value: object) -> int | None:
    if value is None or (isinstance(value, float) and np.isnan(value)):
        return None
    if isinstance(value, (bool, np.bool_)):
        return int(bool(value))
    if isinstance(value, (int, np.integer)):
        if value in (0, 1):
            return int(value)
        return None
    if isinstance(value, (float, np.floating)):
        if value in (0.0, 1.0):
            return int(value)
        return None

    text = str(value).strip().lower()
    if text in _TRUE_VALUES:
        return 1
    if text in _FALSE_VALUES:
        return 0
    return None


def load_dataset(csv_path: Path) -> tuple[list[str], np.ndarray]:
    if not csv_path.is_file():
        raise FileNotFoundError(f"CSV file not found: {csv_path}")

    df = pd.read_csv(csv_path, encoding="utf-8-sig", dtype=str, keep_default_na=False)
    col_map = {col.strip().lower(): col for col in df.columns}
    required = ("title", "channel", "allow")
    missing = [col for col in required if col not in col_map]
    if missing:
        raise ValueError(
            f"CSV is missing required column(s): {', '.join(missing)}. "
            f"Found: {list(df.columns)}"
        )

    texts: list[str] = []
    labels: list[int] = []
    skipped_label = 0
    skipped_empty = 0

    for _, row in df.iterrows():
        label = parse_allow_label(row[col_map["allow"]])
        if label is None:
            skipped_label += 1
            continue

        title_raw = row[col_map["title"]]
        channel_raw = row[col_map["channel"]]
        if not normalize_text(title_raw) and not normalize_text(channel_raw):
            skipped_empty += 1
            continue

        texts.append(format_passage_text(title_raw, channel_raw))
        labels.append(label)

    if skipped_label:
        print(f"Warning: skipped {skipped_label} row(s) with unparseable 'allow' value.")
    if skipped_empty:
        print(f"Warning: skipped {skipped_empty} row(s) with empty title and channel.")

    if not texts:
        raise ValueError("No valid training rows remain after parsing video_cache.csv.")

    y = np.asarray(labels, dtype=np.int64)
    unique_classes, counts = np.unique(y, return_counts=True)
    class_summary = ", ".join(f"{int(cls)}={int(cnt)}" for cls, cnt in zip(unique_classes, counts))
    print(f"Loaded {len(texts)} samples (class distribution: {class_summary}).")

    if len(unique_classes) < 2:
        raise ValueError(
            "Dataset must contain both classes (allow=0 and allow=1) to train LogisticRegression."
        )

    return texts, y


def mean_pool_and_l2_normalize(last_hidden_state: np.ndarray, attention_mask: np.ndarray) -> np.ndarray:
    mask = attention_mask.astype(np.float32)
    mask_expanded = np.expand_dims(mask, axis=-1)
    summed = np.sum(last_hidden_state.astype(np.float32) * mask_expanded, axis=1)
    counts = np.clip(np.sum(mask_expanded, axis=1), a_min=1e-9, a_max=None)
    pooled = summed / counts
    norms = np.linalg.norm(pooled, axis=1, keepdims=True)
    norms = np.clip(norms, a_min=1e-12, a_max=None)
    return pooled / norms


def batched(items: list[str], batch_size: int) -> Iterable[list[str]]:
    step = max(1, batch_size)
    for start in range(0, len(items), step):
        yield items[start : start + step]


def encode_with_onnx(
    texts: list[str],
    model_path: Path,
    tokenizer_path: Path,
    max_length: int,
    batch_size: int,
) -> np.ndarray:
    import onnxruntime as ort
    from tokenizers import Tokenizer

    if not model_path.is_file():
        raise FileNotFoundError(f"ONNX model not found: {model_path}")
    if not tokenizer_path.is_file():
        raise FileNotFoundError(f"Tokenizer file not found: {tokenizer_path}")

    tokenizer = Tokenizer.from_file(str(tokenizer_path))
    tokenizer.enable_truncation(max_length=max_length)
    pad_id = tokenizer.token_to_id("<pad>")
    if pad_id is None:
        pad_id = 0
    tokenizer.enable_padding(pad_id=pad_id, pad_token="<pad>")

    session = ort.InferenceSession(str(model_path), providers=["CPUExecutionProvider"])
    input_names = {inp.name for inp in session.get_inputs()}

    chunks: list[np.ndarray] = []
    for batch_texts in batched(texts, batch_size):
        encodings = tokenizer.encode_batch(batch_texts)
        input_ids = np.asarray([enc.ids for enc in encodings], dtype=np.int64)
        attention_mask = np.asarray([enc.attention_mask for enc in encodings], dtype=np.int64)

        feed: dict[str, np.ndarray] = {}
        if "input_ids" in input_names:
            feed["input_ids"] = input_ids
        if "attention_mask" in input_names:
            feed["attention_mask"] = attention_mask
        if "token_type_ids" in input_names:
            feed["token_type_ids"] = np.zeros_like(input_ids, dtype=np.int64)

        outputs = session.run(None, feed)
        last_hidden_state = outputs[0]
        chunks.append(mean_pool_and_l2_normalize(last_hidden_state, attention_mask))

    return np.vstack(chunks).astype(np.float32)


def encode_with_sentence_transformers(
    texts: list[str],
    model_id: str,
    max_length: int,
    batch_size: int,
) -> np.ndarray:
    from sentence_transformers import SentenceTransformer

    model = SentenceTransformer(model_id)
    model.max_seq_length = max_length
    embeddings = model.encode(
        texts,
        batch_size=batch_size,
        normalize_embeddings=True,
        show_progress_bar=False,
    )
    return np.asarray(embeddings, dtype=np.float32)


def encode_with_transformers(
    texts: list[str],
    model_id: str,
    max_length: int,
    batch_size: int,
) -> np.ndarray:
    import torch
    from transformers import AutoModel, AutoTokenizer

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    tokenizer = AutoTokenizer.from_pretrained(model_id)
    model = AutoModel.from_pretrained(model_id).to(device)
    model.eval()

    chunks: list[np.ndarray] = []
    with torch.no_grad():
        for batch_texts in batched(texts, batch_size):
            encoded = tokenizer(
                batch_texts,
                max_length=max_length,
                padding=True,
                truncation=True,
                return_tensors="pt",
            )
            attention_mask = encoded["attention_mask"].cpu().numpy()
            encoded = {k: v.to(device) for k, v in encoded.items()}
            outputs = model(**encoded)
            last_hidden_state = outputs.last_hidden_state.cpu().numpy()
            chunks.append(mean_pool_and_l2_normalize(last_hidden_state, attention_mask))

    return np.vstack(chunks).astype(np.float32)


def compute_embeddings(texts: list[str], args: argparse.Namespace) -> np.ndarray:
    backend = args.backend
    if backend == "auto":
        try:
            import sentence_transformers  # noqa: F401

            backend = "sentence-transformers"
        except ImportError:
            backend = "transformers"

    print(f"Encoding {len(texts)} samples using backend='{backend}'...")
    if backend == "onnx":
        return encode_with_onnx(
            texts,
            model_path=args.model_path,
            tokenizer_path=args.tokenizer_path,
            max_length=args.max_length,
            batch_size=args.batch_size,
        )
    if backend == "sentence-transformers":
        return encode_with_sentence_transformers(
            texts,
            model_id=args.model_id,
            max_length=args.max_length,
            batch_size=args.batch_size,
        )
    if backend == "transformers":
        return encode_with_transformers(
            texts,
            model_id=args.model_id,
            max_length=args.max_length,
            batch_size=args.batch_size,
        )
    raise ValueError(f"Unsupported backend: {backend}")


def split_dataset(
    embeddings: np.ndarray,
    labels: np.ndarray,
    test_size: float,
    random_state: int,
) -> tuple[np.ndarray, np.ndarray, np.ndarray, np.ndarray]:
    if not (0.0 < test_size < 1.0):
        raise ValueError(f"--test-size must be in (0, 1), got {test_size}")

    _, counts = np.unique(labels, return_counts=True)
    n_samples = len(labels)
    n_classes = len(counts)
    n_test = max(1, int(round(n_samples * test_size)))
    n_train = n_samples - n_test

    can_stratify = (
        np.min(counts) >= 2
        and n_test >= n_classes
        and n_train >= n_classes
    )

    if can_stratify:
        return train_test_split(
            embeddings,
            labels,
            test_size=test_size,
            random_state=random_state,
            stratify=labels,
        )

    print(
        "Warning: dataset is too small or imbalanced for stratified split; "
        "falling back to non-stratified train_test_split."
    )
    return train_test_split(
        embeddings,
        labels,
        test_size=test_size,
        random_state=random_state,
    )


def main() -> None:
    args = parse_args()
    if not (0.0 <= args.threshold_block < args.threshold_allow <= 1.0):
        raise ValueError(
            "Thresholds must satisfy 0.0 <= threshold_block < threshold_allow <= 1.0"
        )

    texts, labels = load_dataset(args.csv)
    embeddings = compute_embeddings(texts, args)
    embedding_dim = int(embeddings.shape[1])

    X_train, X_test, y_train, y_test = split_dataset(
        embeddings,
        labels,
        test_size=args.test_size,
        random_state=args.random_state,
    )

    if len(np.unique(y_train)) < 2:
        raise ValueError(
            "Training split contains only one class. Provide more labeled rows "
            "or adjust --test-size / --random-state."
        )

    class_weight = None if args.class_weight == "none" else "balanced"
    clf = LogisticRegression(
        C=args.c,
        max_iter=1000,
        class_weight=class_weight,
        random_state=args.random_state,
    )
    clf.fit(X_train, y_train)

    y_pred = clf.predict(X_test)
    y_prob = clf.predict_proba(X_test)[:, 1]
    acc = accuracy_score(y_test, y_pred)

    print(f"\nEvaluation results (train={len(y_train)}, test={len(y_test)}):")
    print(f"  Accuracy: {acc:.4f}")
    if len(np.unique(y_test)) == 2:
        auc = roc_auc_score(y_test, y_prob)
        print(f"  ROC-AUC:  {auc:.4f}")
    else:
        print("  ROC-AUC:  N/A (test split contains only one class)")

    print("\nClassification report:")
    print(
        classification_report(
            y_test,
            y_pred,
            labels=[0, 1],
            target_names=["block (0)", "allow (1)"],
            zero_division=0,
        )
    )

    if args.refit_full:
        print("Refitting LogisticRegression on 100% of available samples before saving...")
        clf = LogisticRegression(
            C=args.c,
            max_iter=1000,
            class_weight=class_weight,
            random_state=args.random_state,
        )
        clf.fit(embeddings, labels)

    weights = [float(w) for w in clf.coef_[0].tolist()]
    bias = float(clf.intercept_[0])
    payload = {
        "weights": weights,
        "bias": bias,
        "threshold_allow": float(args.threshold_allow),
        "threshold_block": float(args.threshold_block),
        "embedding_dim": embedding_dim,
        "model": args.model_id,
    }

    output_path: Path = args.output.resolve()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
    print(f"Saved classifier weights to: {output_path} (embedding_dim={embedding_dim})")


if __name__ == "__main__":
    main()
