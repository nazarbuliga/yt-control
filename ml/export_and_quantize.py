#!/usr/bin/env python3
"""Export intfloat/multilingual-e5-small to ONNX and apply dynamic INT8 quantization.

Outputs into --output-dir (default: ml/artifacts):
  - model_quantized.onnx
  - tokenizer.json
"""

from __future__ import annotations

import argparse
import shutil
import tempfile
from pathlib import Path

DEFAULT_MODEL_ID = "intfloat/multilingual-e5-small"
DEFAULT_OUTPUT_DIR = Path(__file__).resolve().parent / "artifacts"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description=(
            "Export a HuggingFace feature-extraction model to ONNX and apply "
            "dynamic INT8 quantization via optimum.onnxruntime."
        )
    )
    parser.add_argument(
        "--model-id",
        default=DEFAULT_MODEL_ID,
        help=f"HuggingFace model ID or local path (default: {DEFAULT_MODEL_ID})",
    )
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=DEFAULT_OUTPUT_DIR,
        help=f"Directory for model_quantized.onnx and tokenizer.json (default: {DEFAULT_OUTPUT_DIR})",
    )
    parser.add_argument(
        "--quant-target",
        choices=("arm64", "avx512_vnni", "avx2"),
        default="arm64",
        help="Dynamic INT8 quantization target architecture (default: arm64 for Android)",
    )
    parser.add_argument(
        "--per-channel",
        action="store_true",
        help="Enable per-channel weight quantization (disabled by default for mobile compatibility)",
    )
    parser.add_argument(
        "--keep-fp32",
        action="store_true",
        help="Also save the unquantized FP32 model.onnx into --output-dir/fp32",
    )
    return parser.parse_args()


def build_quantization_config(target: str, per_channel: bool):
    from optimum.onnxruntime.configuration import AutoQuantizationConfig

    if target == "arm64":
        return AutoQuantizationConfig.arm64(is_static=False, per_channel=per_channel)
    if target == "avx512_vnni":
        return AutoQuantizationConfig.avx512_vnni(is_static=False, per_channel=per_channel)
    if target == "avx2":
        return AutoQuantizationConfig.avx2(is_static=False, per_channel=per_channel)
    raise ValueError(f"Unsupported quantization target: {target}")


def save_tokenizer_json(model_id: str, destination: Path) -> None:
    from transformers import AutoTokenizer

    tokenizer = AutoTokenizer.from_pretrained(model_id, use_fast=True)
    if hasattr(tokenizer, "backend_tokenizer"):
        tokenizer.backend_tokenizer.save(str(destination))
        return

    with tempfile.TemporaryDirectory() as tok_tmp:
        tokenizer.save_pretrained(tok_tmp)
        src = Path(tok_tmp) / "tokenizer.json"
        if not src.is_file():
            raise RuntimeError(
                f"Fast tokenizer did not produce tokenizer.json for '{model_id}'."
            )
        shutil.copy2(src, destination)


def inspect_onnx_model(model_path: Path) -> None:
    try:
        import onnxruntime as ort
    except ImportError:
        return

    session = ort.InferenceSession(str(model_path), providers=["CPUExecutionProvider"])
    inputs = [(inp.name, inp.shape, inp.type) for inp in session.get_inputs()]
    outputs = [(out.name, out.shape, out.type) for out in session.get_outputs()]
    print(f"ONNX inputs:  {inputs}")
    print(f"ONNX outputs: {outputs}")


def main() -> None:
    args = parse_args()
    output_dir: Path = args.output_dir.resolve()
    output_dir.mkdir(parents=True, exist_ok=True)

    from optimum.onnxruntime import ORTModelForFeatureExtraction, ORTQuantizer

    with tempfile.TemporaryDirectory(prefix="e5_onnx_export_") as tmp_dir_str:
        tmp_dir = Path(tmp_dir_str)
        fp32_dir = tmp_dir / "fp32"
        quant_dir = tmp_dir / "quantized"
        fp32_dir.mkdir(parents=True, exist_ok=True)
        quant_dir.mkdir(parents=True, exist_ok=True)

        print(f"[1/4] Exporting '{args.model_id}' to FP32 ONNX...")
        ort_model = ORTModelForFeatureExtraction.from_pretrained(
            args.model_id,
            export=True,
        )
        ort_model.save_pretrained(fp32_dir)

        if args.keep_fp32:
            fp32_dest = output_dir / "fp32"
            if fp32_dest.exists():
                shutil.rmtree(fp32_dest)
            shutil.copytree(fp32_dir, fp32_dest)
            print(f"      Saved FP32 export to: {fp32_dest}")

        print(
            f"[2/4] Applying dynamic INT8 quantization "
            f"(target={args.quant_target}, per_channel={args.per_channel})..."
        )
        qconfig = build_quantization_config(args.quant_target, args.per_channel)
        quantizer = ORTQuantizer.from_pretrained(fp32_dir)
        quantizer.quantize(save_dir=quant_dir, quantization_config=qconfig)

        quantized_candidates = [
            quant_dir / "model_quantized.onnx",
            *sorted(quant_dir.glob("*quantized*.onnx")),
        ]
        quantized_src = next((p for p in quantized_candidates if p.is_file()), None)
        if quantized_src is None:
            raise FileNotFoundError(
                f"Quantization finished but no quantized ONNX file was found in {quant_dir}."
            )

        model_dest = output_dir / "model_quantized.onnx"
        shutil.copy2(quantized_src, model_dest)

        print("[3/4] Saving HuggingFace tokenizer.json...")
        tokenizer_dest = output_dir / "tokenizer.json"
        save_tokenizer_json(args.model_id, tokenizer_dest)

    model_size_mb = model_dest.stat().st_size / (1024 * 1024)
    tok_size_mb = tokenizer_dest.stat().st_size / (1024 * 1024)

    print("[4/4] Verifying exported ONNX graph...")
    inspect_onnx_model(model_dest)

    print("\nDone! Generated artifacts:")
    print(f"  - {model_dest} ({model_size_mb:.2f} MB)")
    print(f"  - {tokenizer_dest} ({tok_size_mb:.2f} MB)")


if __name__ == "__main__":
    main()
