"""
Collects YouTube video metadata from:
  1) Existing Room DB (`video_cache` table) on the connected Android device, and
  2) Live scrolling of the YouTube feed via `adb` + `uiautomator dump` (without opening videos),
and batch-labels new videos via Gemini API into `ml/artifacts/video_cache.csv`.
"""

from __future__ import annotations

import argparse
import csv
import json
import os
import re
import sqlite3
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE_NAME = "com.example.ytgeminicontrol"
YOUTUBE_PACKAGE = "com.google.android.youtube"
DEFAULT_ADB = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
DEFAULT_MODELS = ("gemini-3.5-flash-lite", "gemini-flash-latest")

CARD_END_MARKERS = (
    "– відтворити відео",
    "- відтворити відео",
    "– play video",
    "- play video",
    "– смотреть видео",
    "- смотреть видео",
)

# Example:
# "ГОРДОН У СОБЧАК. Посмотрел ЭТО за вас – 37 хвилин і 42 секунди –  – Макашенец - 710 тисяч переглядів - 10 місяців тому – відтворити відео"
DURATION_SPLIT_RE = re.compile(
    r"\s+[–-]\s+\d+\s+(?:годин\S*|хвилин\S*|секунд\S*|hour\S*|minute\S*|second\S*|час\S*|минут\S*|секунд\S*).*$",
    re.IGNORECASE,
)
CHANNEL_TAIL_RE = re.compile(
    r"\s+[–-]\s+([^–-]+?)(?:,\s*(?:підтверджено|verified|подтверждено))?\s+-\s+[\d.,\s\u00a0]+.*$",
    re.IGNORECASE,
)


def resolve_adb(adb_arg: str | None) -> str:
    if adb_arg:
        return adb_arg
    if os.path.exists(DEFAULT_ADB):
        return DEFAULT_ADB
    return "adb"


def run_adb(adb: str, serial: str | None, args: list[str], check: bool = True) -> subprocess.CompletedProcess:
    cmd = [adb]
    if serial:
        cmd.extend(["-s", serial])
    cmd.extend(args)
    return subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace", check=check)


def export_existing_db(adb: str, serial: str | None) -> list[dict[str, str | bool]]:
    rows: list[dict[str, str | bool]] = []
    with tempfile.TemporaryDirectory() as tmp:
        tmp_dir = Path(tmp)
        for suffix in ("", "-wal", "-shm"):
            remote_name = f"yt_gemini_control.db{suffix}"
            cmd = [adb]
            if serial:
                cmd.extend(["-s", serial])
            cmd.extend(["exec-out", "run-as", PACKAGE_NAME, "cat", f"databases/{remote_name}"])
            res = subprocess.run(cmd, capture_output=True, check=False)
            if res.returncode == 0 and res.stdout:
                (tmp_dir / remote_name).write_bytes(res.stdout)

        db_path = tmp_dir / "yt_gemini_control.db"
        if not db_path.exists():
            print("[db] Could not pull yt_gemini_control.db; starting with 0 cached rows.")
            return rows

        conn = sqlite3.connect(str(db_path))
        try:
            cur = conn.cursor()
            cur.execute("SELECT title, channel, allow FROM video_cache")
            for title, channel, allow in cur.fetchall():
                t = normalize_ws(title or "")
                c = normalize_ws(channel or "")
                if t:
                    rows.append({"title": t, "channel": c, "allow": bool(allow)})
        finally:
            conn.close()

    print(f"[db] Exported {len(rows)} existing rows from video_cache.")
    return rows


def normalize_ws(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def parse_feed_card(desc: str) -> tuple[str, str] | None:
    lower = desc.lower().strip()
    if not any(lower.endswith(m) for m in CARD_END_MARKERS):
        return None

    # Extract title before " – <duration> ..."
    title_part = DURATION_SPLIT_RE.sub("", desc).strip()
    if not title_part or title_part == desc.strip():
        return None

    # Extract channel from " – <channel>[, verified] - <views> ..."
    channel = ""
    parts = re.split(r"\s+–\s+", desc)
    for part in parts:
        m = re.match(
            r"^(.+?)(?:,\s*(?:підтверджено|verified|подтверждено))?\s+-\s+[\d.,\s\u00a0]+(?:тис|млн|тыс|k|m|b|\w+)?\s*(?:перегляд|view|просмотр)",
            part.strip(),
            re.IGNORECASE,
        )
        if m:
            channel = normalize_ws(m.group(1))
            break

    if not channel:
        m2 = CHANNEL_TAIL_RE.search(desc)
        if m2:
            channel = normalize_ws(m2.group(1))

    return normalize_ws(title_part), channel


def collect_from_youtube_feed(
    adb: str,
    serial: str | None,
    target_new: int,
    existing_keys: set[tuple[str, str]],
    max_swipes: int = 120,
) -> list[tuple[str, str]]:
    if target_new <= 0:
        return []

    print(f"[feed] Launching YouTube and collecting up to {target_new} unique feed videos (no videos opened)...")
    run_adb(adb, serial, ["shell", "am", "start", "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", YOUTUBE_PACKAGE], check=False)
    time.sleep(2.0)

    collected: list[tuple[str, str]] = []
    seen = set(existing_keys)
    stale_swipes = 0

    with tempfile.TemporaryDirectory() as tmp:
        local_xml = Path(tmp) / "feed.xml"
        for swipe_idx in range(max_swipes):
            if len(collected) >= target_new:
                break

            dump_res = run_adb(adb, serial, ["shell", "uiautomator", "dump", "/sdcard/ft_feed.xml"], check=False)
            added_this_screen = 0
            if dump_res.returncode == 0:
                run_adb(adb, serial, ["pull", "/sdcard/ft_feed.xml", str(local_xml)], check=False)
                if local_xml.exists():
                    try:
                        tree = ET.parse(str(local_xml))
                        for node in tree.iter("node"):
                            desc = node.attrib.get("content-desc", "").strip()
                            if len(desc) < 20:
                                continue
                            parsed = parse_feed_card(desc)
                            if not parsed:
                                continue
                            key = (parsed[0].lower(), parsed[1].lower())
                            if key not in seen:
                                seen.add(key)
                                collected.append(parsed)
                                added_this_screen += 1
                                if len(collected) >= target_new:
                                    break
                    except ET.ParseError:
                        pass

            stale_swipes = 0 if added_this_screen > 0 else stale_swipes + 1
            if (swipe_idx + 1) % 5 == 0 or added_this_screen > 0:
                print(f"[feed] swipe {swipe_idx + 1}/{max_swipes}: +{added_this_screen} (total new={len(collected)}/{target_new})")

            if stale_swipes >= 10:
                print("[feed] Reached end of feed or no new cards after 10 swipes; stopping.")
                break

            run_adb(adb, serial, ["shell", "input", "swipe", "540", "1900", "540", "520", "320"], check=False)
            time.sleep(1.1)

        run_adb(adb, serial, ["shell", "rm", "-f", "/sdcard/ft_feed.xml"], check=False)

    return collected


def call_gemini_batch(api_key: str, batch: list[tuple[str, str]]) -> list[bool]:
    items = [{"id": i, "title": t[:120], "channel": c[:60]} for i, (t, c) in enumerate(batch)]
    prompt = (
        "Classify each YouTube video in the JSON array.\n"
        "Rules:\n"
        "- allow=true ONLY for EDUCATION (science, lectures, programming, engineering, tutorials, philosophy, study, documentary).\n"
        "- allow=false for ENTERTAINMENT (memes, gaming, vlogs, reaction, drama, music, comedy, podcasts, news/gossip, sports).\n"
        "Return a JSON array of booleans of the EXACT same length and order as input, e.g. [true, false, ...].\n"
        f"Videos:\n{json.dumps(items, ensure_ascii=False)}"
    )
    payload = json.dumps(
        {
            "contents": [{"role": "user", "parts": [{"text": prompt}]}],
            "generationConfig": {"temperature": 0.0, "responseMimeType": "application/json"},
        }
    ).encode("utf-8")

    for model in DEFAULT_MODELS:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
        req = urllib.request.Request(
            url,
            data=payload,
            headers={"Content-Type": "application/json", "x-goog-api-key": api_key},
            method="POST",
        )
        for attempt in range(3):
            try:
                with urllib.request.urlopen(req, timeout=45) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                text = body["candidates"][0]["content"]["parts"][0]["text"]
                parsed = json.loads(text)
                if isinstance(parsed, list) and len(parsed) == len(batch):
                    return [bool(x) for x in parsed]
                raise ValueError(f"Unexpected response shape: len={len(parsed) if isinstance(parsed, list) else type(parsed)}")
            except urllib.error.HTTPError as e:
                if e.code == 404:
                    break
                if e.code == 429 and attempt < 2:
                    wait = 15 * (attempt + 1)
                    print(f"[gemini] HTTP 429 rate limit, sleeping {wait}s...")
                    time.sleep(wait)
                    continue
                raise
    raise RuntimeError("All Gemini models failed for batch")


def main() -> int:
    parser = argparse.ArgumentParser(description="Collect YouTube feed & DB cache and batch-label via Gemini.")
    parser.add_argument("--adb", default=None, help="Path to adb executable")
    parser.add_argument("--serial", default=None, help="ADB device serial")
    parser.add_argument("--target-new", type=int, default=300, help="Number of new feed videos to collect (0 = DB only)")
    parser.add_argument("--batch-size", type=int, default=40, help="Videos per Gemini batch request")
    parser.add_argument("--api-key", default=os.environ.get("GEMINI_API_KEY", ""), help="Gemini API key (or GEMINI_API_KEY env)")
    parser.add_argument("--output", default=str(Path(__file__).resolve().parent / "artifacts" / "video_cache.csv"))
    args = parser.parse_args()

    adb = resolve_adb(args.adb)
    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    # Load existing CSV if present
    rows_by_key: dict[tuple[str, str], dict[str, str | bool]] = {}
    if out_path.exists():
        with out_path.open("r", encoding="utf-8", newline="") as f:
            for r in csv.DictReader(f):
                t = normalize_ws(r.get("title", ""))
                c = normalize_ws(r.get("channel", ""))
                if t:
                    rows_by_key[(t.lower(), c.lower())] = {
                        "title": t,
                        "channel": c,
                        "allow": r.get("allow", "").strip().lower() in ("true", "1", "yes"),
                    }

    for r in export_existing_db(adb, args.serial):
        k = (str(r["title"]).lower(), str(r["channel"]).lower())
        rows_by_key.setdefault(k, r)

    new_videos = collect_from_youtube_feed(
        adb=adb,
        serial=args.serial,
        target_new=args.target_new,
        existing_keys=set(rows_by_key.keys()),
    )

    if new_videos:
        if not args.api_key:
            print(f"[warn] Collected {len(new_videos)} new videos, but GEMINI_API_KEY is not set; skipping Gemini labeling.")
        else:
            print(f"[gemini] Batch-labeling {len(new_videos)} videos in chunks of {args.batch_size}...")
            for start in range(0, len(new_videos), args.batch_size):
                chunk = new_videos[start : start + args.batch_size]
                labels = call_gemini_batch(args.api_key, chunk)
                for (t, c), allow in zip(chunk, labels):
                    rows_by_key[(t.lower(), c.lower())] = {"title": t, "channel": c, "allow": allow}
                print(f"[gemini] Labeled {min(start + len(chunk), len(new_videos))}/{len(new_videos)}")
                time.sleep(1.0)

    with out_path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=["title", "channel", "allow"])
        writer.writeheader()
        for r in rows_by_key.values():
            writer.writerow({"title": r["title"], "channel": r["channel"], "allow": "true" if r["allow"] else "false"})

    allow_cnt = sum(1 for r in rows_by_key.values() if r["allow"])
    block_cnt = len(rows_by_key) - allow_cnt
    print(f"[done] Saved {len(rows_by_key)} total rows to {out_path} (allow={allow_cnt}, block={block_cnt}).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
