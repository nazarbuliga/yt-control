"""
Hybrid PC YouTube dataset collector & labeler for FocusTube ML classifier.

Combines 3 sources into ml/artifacts/video_cache.csv:
  1) Existing labeled rows from ml/artifacts/video_cache.csv (e.g. phone Room DB).
  2) Option 1 (0 API tokens): Clear educational & entertainment videos scraped via yt-dlp
     across diverse UK / EN / RU search queries (capped per channel to prevent bias).
  3) Option 2 (Gemini API batch-labeled): Borderline / gray-area videos (podcasts, tech
     reviews, science-pop, video essays, trending) scraped via yt-dlp and batch-labeled
     in chunks of 50 via Gemini API.

Usage:
  # Step A: Scrape Option 1 + Option 2 pool (works without API key; labels Option 2 if GEMINI_API_KEY is set)
  python ml/collect_pc_hybrid.py

  # Step B: Label saved borderline pool once GEMINI_API_KEY is set
  python ml/collect_pc_hybrid.py --label-only --api-key YOUR_KEY
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import re
import socket
import subprocess
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

DEFAULT_ARTIFACTS_DIR = Path(__file__).resolve().parent / "artifacts"
DEFAULT_MODELS = ("gemini-3.5-flash-lite", "gemini-flash-latest")

# Clear educational queries (Option 1 -> allow=True, 0 tokens)
CLEAR_EDU_QUERIES = [
    # Ukrainian
    "лекція фізика університет",
    "програмування python уроки українською",
    "історія україни лекція",
    "математика підготовка нмт пояснення",
    "алгоритми та структури даних курс",
    "біологія клітина лекція",
    "філософія курс лекцій українською",
    "інженерія електроніка урок",
    "українська мова правопис урок",
    "хімія уроки пояснення",
    "економіка основи лекція",
    "астрономія космос документальний",
    "лінійна алгебра матриці урок",
    "теорія ймовірностей статистика лекція",
    "основи баз даних sql курс",
    "веб розробка html css javascript урок",
    "git github для початківців урок",
    "linux адміністрування команди урок",
    "кібербезпека мережі tcp ip лекція",
    "біографія історія постаті документальний",
    "географія клімат геологія лекція",
    "література аналіз твору урок",
    "англійська граматика часи пояснення",
    "німецька мова уроки з нуля",
    "анатомія людини фізіологія лекція",
    "психологія когнітивні упередження лекція",
    "архітектура урбаністика історія",
    "фізика електрика магнетизм урок",
    "нейронні мережі машинне навчання пояснення",
    "docker kubernetes для розробників урок",
    # English
    "mit opencourseware lecture",
    "stanford cs lecture full",
    "3blue1brown math explained",
    "system design architecture tutorial",
    "rust programming tutorial full course",
    "c++ pointers memory management tutorial",
    "organic chemistry lecture khan academy",
    "quantum mechanics university lecture",
    "machine learning math intuition",
    "history documentary ancient civilizations",
    "electrical engineering circuit analysis tutorial",
    "philosophy ethics university lecture",
    "harvard cs50 full lecture",
    "kotlin android jetpack compose tutorial",
    "operating systems processes threads lecture",
    "compilers parsing llvm tutorial",
    "distributed systems consensus raft lecture",
    "linear algebra eigenvalues eigenvectors",
    "calculus integrals derivatives explained",
    "molecular biology dna replication animation",
    "astrophysics black holes lecture",
    "economics macroeconomics university course",
    "cognitive neuroscience lecture",
    "embedded systems stm32 microcontroller tutorial",
    "fpga verilog digital logic design",
    "cryptography rsa elliptic curves explained",
    "computer graphics shaders raytracing tutorial",
    "clean architecture software engineering talk",
    "statistics hypothesis testing explained",
    "world war 2 documentary history",
    "roman empire history documentary",
    "linguistics etymology language history",
    # Russian
    "лекция физика мгу",
    "алгоритмы программирование курс",
    "история лекция научная",
    "математический анализ лекция",
    "язык программирования си уроки",
    "нейробиология лекция университет",
    "линукс сети администрирование курс",
    "базы данных postgresql оптимизация лекция",
    "астрофизика космология лекция",
    "органическая химия курс лекций",
    "биология эволюция лекция",
    "философия античность лекция",
    "линейная алгебра курс лекций",
    "архитектура компьютера процессор лекция",
    "экономика теория игр лекция",
]

# Clear entertainment queries (Option 1 -> allow=False, 0 tokens)
CLEAR_ENT_QUERIES = [
    # Ukrainian
    "летсплей майнкрафт українською",
    "стендап комедія україна",
    "влог розпаковка челендж",
    "реакція на кліпи смішні відео",
    "стрім кс2 нарізка смішних моментів",
    "пранки приколи україна",
    "музичний кліп прем'єра",
    "шоу імпровізація гумор",
    "футбол огляд матчу голи",
    "блогер лайфстайл день зі мною",
    "дота 2 стрім нарізка",
    "сталкер 2 проходження українською",
    "ліга сміху найкраще",
    "українські пісні хіти кліп",
    "реакція на треш шоу",
    "кулінарний челендж їжа на 24 години",
    "авто влог тест драйв дріфт",
    "тест на психіку приколи коти",
    "розпаковка посилок аліекспрес",
    "фіфа футбольні челенджі",
    "фортнайт українською перемога",
    "вечірнє шоу інтерв'ю зірки",
    "меми тік ток підбірка",
    "ведьмак прохождение стрим",
    # English
    "minecraft survival lets play",
    "stand up comedy special full",
    "try not to laugh funny compilation",
    "twitch stream highlights funny moments",
    "celebrity drama gossip reaction",
    "prank challenge vlog",
    "valorant montage highlights",
    "official music video pop",
    "gta 5 rp funny moments",
    "mukbang asmr eating show",
    "mrbeast challenge video",
    "elden ring boss fight playthrough",
    "league of legends funny moments",
    "apex legends gameplay montage",
    "fortnite battle royale funny",
    "nba basketball highlights dunk",
    "ufc knockout highlights",
    "late night show comedy monologue",
    "tiktok memes compilation",
    "reacting to weirdest videos",
    "haul shopping try on vlog",
    "music concert live performance",
    "roblox obby funny gameplay",
    "cs2 pro highlights clutch",
    "speedrun fail funny compilation",
    # Russian
    "летсплей майнкрафт прохождение",
    "стендап комики лучшее",
    "реакция на смешные видео мемы",
    "влог челлендж пранк",
    "нарезка стрима твич угар",
    "шоу юмор импровизация",
    "чбд шоу юмор лучшее",
    "дота 2 приколы моменты",
    "кс 2 фрагмуви приколы",
    "музыкальный клип новинка",
    "обзор треш фильма угар",
    "реакция на шоу пацанки",
    "гта 5 онлайн угар",
    "подборка приколов коты",
    "интервью шоу блогер",
]

# Borderline / gray-area queries (Option 2 -> labeled via Gemini API in batches)
BORDERLINE_QUERIES = [
    "научпоп цікаві факти україна",
    "подкаст про бізнес та життя",
    "огляд нового айфона чи ноутбука",
    "відеоесе про гру розбір сюжету",
    "історія успіху мільярдерів",
    "подорожі документальний влог",
    "політика новини аналітика україна",
    "психологія стосунки поради",
    "криптовалюта трейдинг заробіток",
    "фітнес тренування мотивація",
    "подкаст про IT кар'єру зарплати",
    "огляд електромобіля тесла",
    "розбір фільму прихований сенс",
    "наукові міфи руйнування",
    "урбаністика транспорт міста",
    "інвестиції акції пасивний дохід",
    "кулінарія рецепт шеф кухар",
    "космічні новини spacex запуск",
    "біографія винахідника документалка",
    "шахи розбір партії стратегія",
    "tech review smartphone comparison",
    "video essay movie analysis",
    "joe rogan podcast clips",
    "productivity morning routine",
    "ai news hype tools",
    "true crime documentary story",
    "lex fridman podcast interview",
    "veritasium science mystery",
    "linus tech tips pc build",
    "marques brownlee tech review",
    "game design video essay",
    "startup founder interview advice",
    "geopolitics analysis explained",
    "car review supercar comparison",
    "minimalism lifestyle documentary",
    "chess grandmaster game analysis",
    "nutrition diet science myth",
    "photography camera gear review",
    "architecture house tour design",
    "music theory song breakdown",
    "разбор фильма скрытый смысл",
    "интервью ученый подкаст",
    "обзор гаджетов сравнение",
    "эссе про видеоигру лор",
    "финансовая грамотность инвестиции",
    "урбанистика города транспорт",
]


def normalize_ws(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def resolve_ytdlp() -> str:
    venv_ytdlp = Path(sys.executable).parent / "yt-dlp.exe"
    if venv_ytdlp.exists():
        return str(venv_ytdlp)
    return "yt-dlp"


def search_ytdlp(ytdlp: str, query: str, count: int) -> list[tuple[str, str]]:
    cmd = [
        ytdlp,
        "--flat-playlist",
        "--dump-single-json",
        "--no-warnings",
        "--ignore-errors",
        f"ytsearch{count}:{query}",
    ]
    res = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace", check=False)
    if res.returncode != 0 or not res.stdout.strip():
        return []
    try:
        data = json.loads(res.stdout)
    except json.JSONDecodeError:
        return []

    results: list[tuple[str, str]] = []
    for entry in data.get("entries") or []:
        if not isinstance(entry, dict):
            continue
        title = normalize_ws(entry.get("title") or "")
        channel = normalize_ws(entry.get("channel") or entry.get("uploader") or "")
        url = entry.get("url") or entry.get("webpage_url") or ""
        if not title or len(title) < 4:
            continue
        if "/shorts/" in url:
            continue
        results.append((title, channel))
    return results


def scrape_pool(
    ytdlp: str,
    queries: list[str],
    per_query: int,
    max_per_channel: int,
    label_name: str,
) -> list[tuple[str, str]]:
    collected: list[tuple[str, str]] = []
    seen_keys: set[tuple[str, str]] = set()
    channel_counts: dict[str, int] = {}

    print(f"[scrape:{label_name}] Running {len(queries)} queries (x{per_query} each)...")
    with ThreadPoolExecutor(max_workers=6) as pool:
        futures = {pool.submit(search_ytdlp, ytdlp, q, per_query): q for q in queries}
        for i, fut in enumerate(as_completed(futures), 1):
            items = fut.result()
            for title, channel in items:
                key = (title.lower(), channel.lower())
                if key in seen_keys:
                    continue
                ch_key = channel.lower()
                if ch_key and max_per_channel > 0:
                    if channel_counts.get(ch_key, 0) >= max_per_channel:
                        continue
                    channel_counts[ch_key] = channel_counts.get(ch_key, 0) + 1
                seen_keys.add(key)
                collected.append((title, channel))
            if i % 5 == 0 or i == len(queries):
                print(f"[scrape:{label_name}] {i}/{len(queries)} queries done -> {len(collected)} unique videos")
    return collected


def call_gemini_batch(api_key: str, batch: list[tuple[str, str]]) -> list[bool]:
    items = [{"id": i, "title": t[:120], "channel": c[:60]} for i, (t, c) in enumerate(batch)]
    prompt = (
        "Classify each YouTube video in the JSON array.\n"
        "Rules:\n"
        "- allow=true ONLY for EDUCATION (science, lectures, programming, engineering, tutorials, philosophy, study, serious documentary, analytics).\n"
        "- allow=false for ENTERTAINMENT (memes, gaming, vlogs, reaction, drama, music, comedy, casual podcasts, news/gossip, sports, clickbait, lifestyle).\n"
        "Return a JSON array of booleans of the EXACT same length and order as input, e.g. [true, false, ...].\n"
        f"Videos:\n{json.dumps(items, ensure_ascii=False)}"
    )
    payload = json.dumps(
        {
            "contents": [{"role": "user", "parts": [{"text": prompt}]}],
            "generationConfig": {"temperature": 0.0, "responseMimeType": "application/json"},
        }
    ).encode("utf-8")

    for attempt in range(3):
        for model in DEFAULT_MODELS:
            url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}"
            req = urllib.request.Request(url, data=payload, headers={"Content-Type": "application/json"}, method="POST")
            try:
                with urllib.request.urlopen(req, timeout=90) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                text = body["candidates"][0]["content"]["parts"][0]["text"]
                parsed = json.loads(text)
                if isinstance(parsed, list) and len(parsed) == len(batch):
                    return [bool(x) for x in parsed]
                raise ValueError(f"Unexpected Gemini JSON length: expected {len(batch)}, got {type(parsed)}")
            except urllib.error.HTTPError as e:
                err_body = e.read().decode("utf-8", errors="replace")
                if e.code in (404, 429, 500, 503):
                    print(f"[gemini] {model} HTTP {e.code}, trying fallback...")
                    time.sleep(2.0 * (attempt + 1))
                    continue
                raise RuntimeError(f"Gemini HTTP {e.code}: {err_body[:300]}") from e
            except (TimeoutError, socket.timeout, urllib.error.URLError, json.JSONDecodeError, ValueError) as e:
                print(f"[gemini] {model} transient error ({e}), retrying...")
                time.sleep(2.0 * (attempt + 1))
                continue
    raise RuntimeError("All Gemini models failed for batch after retries")


def load_existing_csv(csv_path: Path) -> list[dict[str, str | bool]]:
    rows: list[dict[str, str | bool]] = []
    if not csv_path.exists():
        return rows
    with csv_path.open("r", encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        for row in reader:
            title = normalize_ws(row.get("title", ""))
            channel = normalize_ws(row.get("channel", ""))
            allow_raw = str(row.get("allow", "")).strip().lower()
            if title and allow_raw in ("true", "1", "yes", "false", "0", "no"):
                rows.append({
                    "title": title,
                    "channel": channel,
                    "allow": allow_raw in ("true", "1", "yes"),
                })
    return rows


def save_csv(csv_path: Path, rows: list[dict[str, str | bool]]) -> None:
    csv_path.parent.mkdir(parents=True, exist_ok=True)
    with csv_path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=["title", "channel", "allow"])
        writer.writeheader()
        for row in rows:
            writer.writerow({
                "title": row["title"],
                "channel": row["channel"],
                "allow": "true" if row["allow"] else "false",
            })


def merge_rows(
    existing: list[dict[str, str | bool]],
    new_rows: list[dict[str, str | bool]],
) -> list[dict[str, str | bool]]:
    merged: list[dict[str, str | bool]] = []
    seen: set[tuple[str, str]] = set()
    for row in existing + new_rows:
        key = (str(row["title"]).lower(), str(row["channel"]).lower())
        if key not in seen:
            seen.add(key)
            merged.append(row)
    return merged


def main() -> int:
    parser = argparse.ArgumentParser(description="Hybrid PC YouTube dataset collector & Gemini batch labeler")
    parser.add_argument("--output-csv", type=Path, default=DEFAULT_ARTIFACTS_DIR / "video_cache.csv")
    parser.add_argument("--borderline-json", type=Path, default=DEFAULT_ARTIFACTS_DIR / "borderline_unlabeled.json")
    parser.add_argument("--per-query", type=int, default=40, help="Videos per search query (default: 40)")
    parser.add_argument("--max-per-channel", type=int, default=15, help="Max videos per channel in Option 1 (default: 15)")
    parser.add_argument("--batch-size", type=int, default=50, help="Gemini batch size (default: 50)")
    parser.add_argument("--api-key", default=None, help="Gemini API key (defaults to GEMINI_API_KEY env)")
    parser.add_argument("--label-only", action="store_true", help="Skip scraping and only batch-label saved borderline JSON")
    args = parser.parse_args()

    api_key = args.api_key or os.environ.get("GEMINI_API_KEY")
    existing = load_existing_csv(args.output_csv)
    print(f"[init] Loaded {len(existing)} existing rows from {args.output_csv}")

    if not args.label_only:
        ytdlp = resolve_ytdlp()
        edu_items = scrape_pool(ytdlp, CLEAR_EDU_QUERIES, args.per_query, args.max_per_channel, "edu")
        ent_items = scrape_pool(ytdlp, CLEAR_ENT_QUERIES, args.per_query, args.max_per_channel, "ent")
        border_items = scrape_pool(ytdlp, BORDERLINE_QUERIES, args.per_query, max_per_channel=8, label_name="borderline")

        option1_rows: list[dict[str, str | bool]] = []
        for t, c in edu_items:
            option1_rows.append({"title": t, "channel": c, "allow": True})
        for t, c in ent_items:
            option1_rows.append({"title": t, "channel": c, "allow": False})

        merged = merge_rows(existing, option1_rows)
        save_csv(args.output_csv, merged)
        existing_keys = {(str(r["title"]).lower(), str(r["channel"]).lower()) for r in merged}

        border_filtered = [
            {"title": t, "channel": c}
            for (t, c) in border_items
            if (t.lower(), c.lower()) not in existing_keys
        ]
        args.borderline_json.parent.mkdir(parents=True, exist_ok=True)
        args.borderline_json.write_text(json.dumps(border_filtered, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[save] Merged Option 1 + existing -> {len(merged)} rows in {args.output_csv}")
        print(f"[save] Saved {len(border_filtered)} borderline videos to {args.borderline_json}")
        existing = merged

    if not args.borderline_json.exists():
        print("[warn] No borderline_unlabeled.json found; nothing to label.")
        return 0

    border_data = json.loads(args.borderline_json.read_text(encoding="utf-8"))
    if not border_data:
        print("[done] Borderline pool is empty.")
        return 0

    if not api_key:
        print(
            f"[pending] GEMINI_API_KEY is not set. {len(border_data)} borderline videos are ready in {args.borderline_json}. "
            "Run with --label-only --api-key YOUR_KEY or set GEMINI_API_KEY to batch-label them."
        )
        return 0

    print(f"[gemini] Batch-labeling {len(border_data)} borderline videos in chunks of {args.batch_size}...")
    existing_keys = {(str(r["title"]).lower(), str(r["channel"]).lower()) for r in existing}
    pairs = [
        (item["title"], item["channel"])
        for item in border_data
        if (item["title"].lower(), item["channel"].lower()) not in existing_keys
    ]
    current_rows = list(existing)
    for i in range(0, len(pairs), args.batch_size):
        chunk = pairs[i : i + args.batch_size]
        try:
            decisions = call_gemini_batch(api_key, chunk)
        except Exception as e:
            print(f"[warn] Skipping failed batch {i}-{i+len(chunk)}: {e}")
            continue
        batch_rows = [
            {"title": title, "channel": channel, "allow": allow}
            for (title, channel), allow in zip(chunk, decisions)
        ]
        current_rows = merge_rows(current_rows, batch_rows)
        save_csv(args.output_csv, current_rows)
        print(f"[gemini] Labeled {min(i + args.batch_size, len(pairs))}/{len(pairs)} (total csv={len(current_rows)})")
        time.sleep(0.5)

    allow_count = sum(1 for r in current_rows if r["allow"])
    block_count = len(current_rows) - allow_count
    print(f"[done] Saved {len(current_rows)} total rows to {args.output_csv} (allow={allow_count}, block={block_count}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
