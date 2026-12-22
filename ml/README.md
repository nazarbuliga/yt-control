# On-Device ML Pipeline (`intfloat/multilingual-e5-small`)

This directory contains offline Python scripts to build the three artifacts used by the Android app (`LocalVideoClassifier`):

1. `model_quantized.onnx` — INT8 dynamically quantized `intfloat/multilingual-e5-small`
2. `tokenizer.json` — HuggingFace fast tokenizer (Unigram/SentencePiece)
3. `classifier_weights.json` — Logistic regression head weights & thresholds

У цій папці містяться скрипти для підготовки 3 файлів локального класифікатора YouTube-відео на пристрої Android.

---

## 1. Setup / Встановлення залежностей

```bash
cd ml
python -m venv .venv
# Windows PowerShell:
.venv\Scripts\Activate.ps1
# Linux / macOS:
source .venv/bin/activate

pip install -r requirements.txt
```

*(Optional / Опціонально)*: install `sentence-transformers>=2.7.0` if you want to use `--backend sentence-transformers`.

---

## 2. Export & Quantize E5 / Експорт та INT8-квантування

Default quantization target is `arm64` (recommended for Android devices). Use `avx512_vnni` or `avx2` when running on x86 servers/laptops.

```bash
# For Android (default: --quant-target arm64):
python export_and_quantize.py --output-dir artifacts --quant-target arm64

# For x86_64 AVX-512 VNNI servers:
python export_and_quantize.py --output-dir artifacts --quant-target avx512_vnni
```

Generated files / Згенеровані файли:
- `artifacts/model_quantized.onnx`
- `artifacts/tokenizer.json`

---

## 3. Export `video_cache.csv` from Android Room DB / Експорт датасету з Room DB

- Application ID: `com.example.ytgeminicontrol`
- Room database file: `yt_gemini_control.db`
- Table: `video_cache` (`title`, `channel`, `allow`, where `allow` is `1` / `0`)

### Debug build via `adb` + `sqlite3` (Linux / macOS / Git Bash)

```bash
adb exec-out run-as com.example.ytgeminicontrol cat databases/yt_gemini_control.db > yt_gemini_control.db
sqlite3 -header -csv yt_gemini_control.db "SELECT title, channel, allow FROM video_cache;" > video_cache.csv
```

### Windows PowerShell

```powershell
cmd /c "adb exec-out run-as com.example.ytgeminicontrol cat databases/yt_gemini_control.db > yt_gemini_control.db"
cmd /c "sqlite3 -header -csv yt_gemini_control.db \"SELECT title, channel, allow FROM video_cache;\" > video_cache.csv"
```

*(If `sqlite3` is not installed locally, you can also run `adb shell run-as com.example.ytgeminicontrol sqlite3 ...` on emulator images or open `yt_gemini_control.db` in DB Browser for SQLite and export `title, channel, allow` as CSV.)*

---

## 4. Train Logistic Regression Classifier / Тренування класифікатора

`train_classifier.py` reads `video_cache.csv` (`allow` accepts `true/false`, `1/0`, `yes/no`), normalizes whitespace, formats each entry as `"passage: <title> | <channel>"` (or `"passage: <title>"` when `channel` is empty), computes L2-normalized mean-pooled embeddings, evaluates a stratified train/test split, and saves `classifier_weights.json`.

```bash
# Option A: Train on the exact quantized ONNX embeddings used on Android (recommended)
python train_classifier.py \
  --csv video_cache.csv \
  --backend onnx \
  --model-path artifacts/model_quantized.onnx \
  --tokenizer-path artifacts/tokenizer.json \
  --output artifacts/classifier_weights.json

# Option B: Default auto backend (sentence-transformers if installed, otherwise transformers)
python train_classifier.py \
  --csv video_cache.csv \
  --output artifacts/classifier_weights.json
```

Useful flags / Корисні прапорці:
- `--class-weight balanced` — when allow/block classes are imbalanced.
- `--refit-full` — after printing test metrics, refit on 100% of rows before saving.
- `--threshold-allow 0.80 --threshold-block 0.20` — adjust cascade confidence thresholds.

Output format (`classifier_weights.json`):

```json
{
  "weights": [0.0123, -0.0456, "..."],
  "bias": -0.1234,
  "threshold_allow": 0.80,
  "threshold_block": 0.20,
  "embedding_dim": 384,
  "model": "intfloat/multilingual-e5-small"
}
```

---

## 5. Deploy the 3 Files to Android / Розгортання 3 файлів у додатку

Put these 3 files together:
- `model_quantized.onnx`
- `tokenizer.json`
- `classifier_weights.json`

### Option A: Bundle inside the APK (`app/src/main/assets/`)

Copy all 3 files into:

```text
yt-gemini-control/app/src/main/assets/
├── model_quantized.onnx
├── tokenizer.json
└── classifier_weights.json
```

Then rebuild and install the app.

### Option B: Push to app `filesDir` without rebuilding (takes priority over `assets/`)

For debug builds, push via `/data/local/tmp/` and move into `files/` with `run-as`:

```bash
adb push artifacts/model_quantized.onnx /data/local/tmp/
adb push artifacts/tokenizer.json /data/local/tmp/
adb push artifacts/classifier_weights.json /data/local/tmp/

adb shell "run-as com.example.ytgeminicontrol cp /data/local/tmp/model_quantized.onnx files/model_quantized.onnx"
adb shell "run-as com.example.ytgeminicontrol cp /data/local/tmp/tokenizer.json files/tokenizer.json"
adb shell "run-as com.example.ytgeminicontrol cp /data/local/tmp/classifier_weights.json files/classifier_weights.json"

adb shell "rm /data/local/tmp/model_quantized.onnx /data/local/tmp/tokenizer.json /data/local/tmp/classifier_weights.json"
```

After pushing or bundling, open **Settings** in the app and enable **Local ML filter (offline)** / **Локальний ML-фільтр (офлайн)**.
