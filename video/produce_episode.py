#!/usr/bin/env python3
"""One-command Robocode AI episode producer.

Consumes a recorded battle directory (containing latest_battle.mp4, results.csv,
optional battle.log/telemetry.log, and robots/aibots/*.java) and builds a clean,
ready-to-review publishing bundle in video/out/<YYYYMMDD>_<Left>_vs_<Right>/:

  - episode_16x9.mp4      (Full YouTube video w/ bumper, VS, strategy, battle, recap)
  - short_9x16.mp4        (YouTube Short / X highlight cut)
  - thumbnail_16x9.png    (Fighting-game VS card thumbnail)
  - metadata.json         (YouTube title, description, tags, league, playlist)
  - x_post.txt            (Ready to copy-paste for manual X upload)
  - strategy.json, *_script.json, *_audio.wav

Usage:
  set -a && source .env && set +a
  uv run --with pillow --with requests --with openai python video/produce_episode.py \
    --left GPTLuna --right ClaudeHaiku \
    --arena-dir /path/to/arena \
    --league "Cloud Open League"
"""

from __future__ import annotations

import argparse
import datetime
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Any

import requests

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "video"))

from commentary import STRATEGY_PROMPT, synthesize_tts  # noqa: E402
from render_vs_card import (  # noqa: E402
    is_interesting_match,
    load_stats,
    parse_results_csv,
    pretty_name,
    render_card_16x9,
)

METADATA_PROMPT = """You write punchy, curiosity-driven YouTube & X packaging for "Robocode AI Arena"
where AI models code Java battle tanks and fight each other.
Use plain, fun English — NO coding/math jargon.
Return ONLY valid JSON:
{
  "title": "Max 72 chars, exciting and clickable, no clickbait lies",
  "description": "2-4 short engaging lines summarizing the matchup + call to subscribe/comment who should fight next",
  "short_title": "Max 65 chars for YouTube Shorts (include #Shorts)",
  "tags": ["robocode", "ai", "coding", "robots", "..."],
  "x_post": "Punchy 2-3 line X post (under 240 chars) with matchup hook + hashtags"
}"""


def _gemini_json(prompt: str, temperature: float = 0.7) -> dict[str, Any]:
    api_key = os.environ["GEMINI_API_KEY"]
    model = os.environ.get("GEMINI_SCRIPT_MODEL", "gemini-flash-latest")
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    r = requests.post(
        url,
        headers={"x-goog-api-key": api_key},
        json={
            "contents": [{"parts": [{"text": prompt}]}],
            "generationConfig": {"temperature": temperature, "responseMimeType": "application/json"},
        },
        timeout=60,
    )
    r.raise_for_status()
    raw = r.json()["candidates"][0]["content"]["parts"][0]["text"]
    cleaned = re.sub(r"```(?:json)?\s*|\s*```", "", raw).strip()
    return json.loads(cleaned)


def build_default_slug(left: str, right: str, date_str: str | None = None) -> str:
    day = date_str or datetime.datetime.now().strftime("%Y%m%d")
    safe_l = re.sub(r"[^A-Za-z0-9_]+", "", left)
    safe_r = re.sub(r"[^A-Za-z0-9_]+", "", right)
    return f"{day}_{safe_l}_vs_{safe_r}"


def build_metadata(
    left: str,
    right: str,
    league: str,
    results_text: str,
    strategy_bullets: dict[str, list[str]],
) -> dict[str, Any]:
    prompt = (
        f"{METADATA_PROMPT}\n\n"
        f"LEAGUE: {league}\n"
        f"MATCHUP: {pretty_name(left)} vs {pretty_name(right)}\n"
        f"STRATEGIES: {json.dumps(strategy_bullets)}\n"
        f"RESULTS (do NOT spoil exact final score in the title!):\n{results_text[:1000]}"
    )
    data = _gemini_json(prompt, temperature=0.8)
    data.setdefault("league", league)
    data.setdefault("left", left)
    data.setdefault("right", right)
    data.setdefault("privacy_status", "unlisted")
    return data


def main() -> None:
    parser = argparse.ArgumentParser(description="Build a complete Robocode AI publishing bundle.")
    parser.add_argument("--left", required=True)
    parser.add_argument("--right", required=True)
    parser.add_argument("--arena-dir", type=Path, default=ROOT / "arena")
    parser.add_argument("--battle-video", type=Path, help="Override path to raw battle mp4")
    parser.add_argument("--league", default="Robocode AI Arena")
    parser.add_argument("--subtitle", help="Subtitle on VS & scoreboard cards")
    parser.add_argument("--trim-start", type=float, default=8.0)
    parser.add_argument("--trim-end", type=float, default=1.2)
    parser.add_argument("--min-damage", type=int, default=20)
    parser.add_argument("--tts-provider", choices=["gemini", "openai", "kokoro"], default="gemini")
    parser.add_argument("--out-root", type=Path, default=ROOT / "video" / "out")
    parser.add_argument("--slug", help="Optional explicit episode folder name")
    args = parser.parse_args()

    arena = args.arena_dir
    battle_video = args.battle_video or (arena / "latest_battle.mp4")
    results_path = arena / "results.csv"
    battle_log = arena / "battle.log"

    if not battle_video.exists():
        raise FileNotFoundError(f"Battle video not found: {battle_video}")
    results_rows = parse_results_csv(results_path)
    if args.min_damage > 0 and not is_interesting_match(results_rows, args.min_damage, battle_log):
        print(f"Skipping dud/disabled match ({args.left} vs {args.right}).")
        sys.exit(2)

    slug = args.slug or build_default_slug(args.left, args.right)
    ep_dir = args.out_root / slug
    ep_dir.mkdir(parents=True, exist_ok=True)

    # 1. Thumbnail
    stats = load_stats()
    subtitle = args.subtitle or f"{args.league.upper()}  •  {pretty_name(args.left)} VS {pretty_name(args.right)}"
    thumb_path = ep_dir / "thumbnail_16x9.png"
    render_card_16x9(args.left, args.right, "ROBOCODE AI ARENA", subtitle, stats).save(thumb_path)

    # 2. Generate plain-English strategy + vs/strategy/inmatch scripts
    left_java_path = arena / "robots" / "aibots" / f"{args.left}.java"
    right_java_path = arena / "robots" / "aibots" / f"{args.right}.java"
    left_java = left_java_path.read_text(encoding="utf-8", errors="ignore")[:5000] if left_java_path.exists() else ""
    right_java = right_java_path.read_text(encoding="utf-8", errors="ignore")[:5000] if right_java_path.exists() else ""

    bundle = _gemini_json(
        f"{STRATEGY_PROMPT}\n\nLEFT ({pretty_name(args.left)}):\n{left_java}\n\nRIGHT ({pretty_name(args.right)}):\n{right_java}",
        temperature=0.7,
    )
    strategy_bullets = {"left": bundle["left"], "right": bundle["right"]}
    (ep_dir / "strategy.json").write_text(json.dumps(strategy_bullets, indent=2), encoding="utf-8")
    (ep_dir / "vs_script.json").write_text(json.dumps(bundle["vs_narration"], indent=2), encoding="utf-8")
    (ep_dir / "strategy_script.json").write_text(json.dumps(bundle["strategy_narration"], indent=2), encoding="utf-8")
    (ep_dir / "inmatch_script.json").write_text(json.dumps(bundle["inmatch_narration"], indent=2), encoding="utf-8")

    # 3. Post-match recap script (short, playful, plain English)
    results_text = results_path.read_text(encoding="utf-8", errors="ignore")
    recap_prompt = (
        "Write a punchy, playful 4-line 2-host post-match recap (~15s spoken) for the Final Scoreboard. "
        "Plain everyday English, NO coding/math jargon, light roasting encouraged.\n"
        f"MATCHUP: {pretty_name(args.left)} vs {pretty_name(args.right)}\n"
        f"RESULTS:\n{results_text}\n"
        'Return ONLY JSON: {"lines": [{"speaker":"HOST_A","text":"..."},{"speaker":"HOST_B","text":"..."}]}'
    )
    recap_lines = _gemini_json(recap_prompt, temperature=0.85).get("lines", [])
    (ep_dir / "recap_script.json").write_text(json.dumps(recap_lines, indent=2), encoding="utf-8")

    # 4. Synthesize all 4 narration tracks
    for part, lines in (
        ("vs", bundle["vs_narration"]),
        ("strategy", bundle["strategy_narration"]),
        ("inmatch", bundle["inmatch_narration"]),
        ("recap", recap_lines),
    ):
        synthesize_tts(args.tts_provider, lines, ep_dir / f"{part}_audio.wav")

    # 5. Generate YouTube + X metadata
    metadata = build_metadata(args.left, args.right, args.league, results_text, strategy_bullets)
    (ep_dir / "metadata.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    (ep_dir / "x_post.txt").write_text(metadata.get("x_post", "") + "\n", encoding="utf-8")

    # 6. Assemble both 16:9 and 9:16 videos
    cmd = [
        sys.executable, str(ROOT / "video" / "assemble_video.py"),
        "--battle-video", str(battle_video),
        "--results", str(results_path),
        "--battle-log", str(battle_log),
        "--left", args.left,
        "--right", args.right,
        "--title", "ROBOCODE AI ARENA",
        "--subtitle", subtitle,
        "--vs-audio", str(ep_dir / "vs_audio.wav"),
        "--strategy-json", str(ep_dir / "strategy.json"),
        "--strategy-audio", str(ep_dir / "strategy_audio.wav"),
        "--audio", str(ep_dir / "inmatch_audio.wav"),
        "--scoreboard-audio", str(ep_dir / "recap_audio.wav"),
        "--trim-start", str(args.trim_start),
        "--trim-end", str(args.trim_end),
        "--transition", "fadeblack",
        "--fade-duration", "0.5",
        "--min-damage", str(args.min_damage),
        "--out-dir", str(ep_dir),
    ]
    subprocess.run(cmd, check=True)
    print(f"\n✅ Episode bundle ready: {ep_dir}")


if __name__ == "__main__":
    main()
