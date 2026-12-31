#!/usr/bin/env python3
"""Generate energetic 2-host esports commentary scripts and expressive TTS audio.

Recommended low-cost, high-energy default:
  - Script: Gemini 2.5 Flash (`GEMINI_API_KEY`)
  - TTS:    Gemini 2.5 Flash TTS (`gemini-2.5-flash-preview-tts`, multi-speaker)
Alternatives:
  - OpenAI: `gpt-4o-mini` + `gpt-4o-mini-tts` (`OPENAI_API_KEY`)
  - Local:  Ollama + Kokoro TTS (free fallback for offline testing)

Usage:
  uv run --with requests --with openai python video/commentary.py \
    --left YiCoder_9b --right DeepseekCoder_6_7b \
    --results arena/results.csv --telemetry arena/logs/<session>/match_1/telemetry.log \
    --script-provider gemini --tts-provider gemini \
    --out video/out/commentary.wav
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import re
import tempfile
import wave
from pathlib import Path
from typing import Any

import requests

STRATEGY_PROMPT = """You summarize two AI-written Robocode battle tanks for everyday YouTube viewers.
Write 3 ultra-short bullets per bot (max 8 words each) in plain, fun English.
NO coding or math jargon (never say "perpendicular", "linear predictive lead", "latency-adjusted",
"velocity projection", "boundary margins", or "execute loop").
Say things like "Circles the enemy and switches direction", "Steers away from walls",
"Aims ahead of moving targets", "Fires nonstop while dodging".
Also write a warm 2-line announcer intro (HOST_A then HOST_B, ~10s) for the VS screen,
a 2-line strategy narration (HOST_A then HOST_B, ~10s), and a punchy 2-line in-match
hype call (HOST_A then HOST_B, ~8s, NO spoilers).
Return ONLY valid JSON:
{
  "left": ["...","...","..."],
  "right": ["...","...","..."],
  "vs_narration": [{"speaker":"HOST_A","text":"..."},{"speaker":"HOST_B","text":"..."}],
  "strategy_narration": [{"speaker":"HOST_A","text":"..."},{"speaker":"HOST_B","text":"..."}],
  "inmatch_narration": [{"speaker":"HOST_A","text":"..."},{"speaker":"HOST_B","text":"..."}]
}"""


SYSTEM_PROMPT = """You are writing a high-energy, genuinely funny 2-host esports shoutcaster script
for "Robocode AI Arena", where AI models write Java battle tanks from scratch and fight 1v1.

Speakers:
- HOST_A (Play-by-Play): Fast, punchy, dramatic, keeps momentum moving.
- HOST_B (Color Analyst): Reacts with hype, humor, and calls out clever coding or hilarious bugs (wall crashes, misses, comebacks).

Rules:
- Keep it tight: 8-12 short back-and-forth lines total (roughly 35-55 seconds spoken).
- Use plain, everyday English that anyone can enjoy — NO coding/math jargon (avoid phrases like "strafe perpendicular", "linear predictive lead", "latency-adjusted", "velocity projection", or "boundary margins"). Say "dodges sideways", "aims ahead", "hugs the wall", etc. instead.
- Bring playful humor and light roasting when a bot does something silly or gets stomped.
- NO stage directions, NO asterisks, NO markdown, NO all-caps words.
- Ground every claim in the provided match stats/results/context.
- Output ONLY valid JSON array of objects:
  [{"speaker": "HOST_A", "text": "..."}, {"speaker": "HOST_B", "text": "..."}]
"""


def parse_telemetry_stats(telemetry_path: Path | None) -> dict[str, dict[str, int]]:
    stats: dict[str, dict[str, int]] = {}
    if not telemetry_path or not telemetry_path.exists():
        return stats
    rx = re.compile(r"\[TELEMETRY\]\s*(\{.*\})")
    with open(telemetry_path, "r", encoding="utf-8", errors="ignore") as f:
        for line in f:
            m = rx.search(line)
            if not m:
                continue
            try:
                e = json.loads(m.group(1))
            except json.JSONDecodeError:
                continue
            bot = e.get("bot", "Unknown")
            bucket = stats.setdefault(
                bot,
                {"hits_landed": 0, "hits_received": 0, "rams": 0, "wall_crashes": 0, "wins": 0},
            )
            evt = e.get("event")
            if evt == "bullet_hit":
                bucket["hits_landed"] += 1
            elif evt == "hit_by_bullet":
                bucket["hits_received"] += 1
            elif evt == "hit_robot":
                bucket["rams"] += 1
            elif evt == "hit_wall":
                bucket["wall_crashes"] += 1
            elif evt == "win":
                bucket["wins"] += 1
    return stats


def _extract_json_array(raw: str) -> list[dict[str, str]]:
    cleaned = re.sub(r"```(?:json)?\s*|\s*```", "", raw).strip()
    start = cleaned.find("[")
    end = cleaned.rfind("]")
    if start == -1 or end == -1:
        raise ValueError(f"LLM did not return a JSON array: {raw[:200]}")
    data = json.loads(cleaned[start : end + 1])
    return [
        {"speaker": str(item.get("speaker", "HOST_A")), "text": str(item.get("text", "")).strip()}
        for item in data
        if str(item.get("text", "")).strip()
    ]


def generate_script(provider: str, user_prompt: str) -> list[dict[str, str]]:
    if provider == "gemini":
        api_key = os.environ["GEMINI_API_KEY"]
        model = os.environ.get("GEMINI_SCRIPT_MODEL", "gemini-flash-latest")
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
        payload = {
            "system_instruction": {"parts": [{"text": SYSTEM_PROMPT}]},
            "contents": [{"parts": [{"text": user_prompt}]}],
            "generationConfig": {"temperature": 0.9, "responseMimeType": "application/json"},
        }
        r = requests.post(url, headers={"x-goog-api-key": api_key}, json=payload, timeout=60)
        r.raise_for_status()
        text = r.json()["candidates"][0]["content"]["parts"][0]["text"]
        return _extract_json_array(text)

    if provider == "openai":
        from openai import OpenAI

        client = OpenAI(api_key=os.environ["OPENAI_API_KEY"])
        model = os.environ.get("OPENAI_SCRIPT_MODEL", "gpt-4o-mini")
        resp = client.chat.completions.create(
            model=model,
            temperature=0.9,
            messages=[
                {"role": "system", "content": SYSTEM_PROMPT},
                {"role": "user", "content": user_prompt},
            ],
        )
        return _extract_json_array(resp.choices[0].message.content or "[]")

    if provider == "ollama":
        base_url = os.environ.get("OLLAMA_BASE_URL", "http://localhost:11434")
        model = os.environ.get("OLLAMA_SCRIPT_MODEL", "llama3.1:8b")
        r = requests.post(
            f"{base_url}/api/generate",
            json={"model": model, "prompt": f"{SYSTEM_PROMPT}\n\n{user_prompt}", "stream": False},
            timeout=120,
        )
        r.raise_for_status()
        return _extract_json_array(r.json().get("response", ""))

    raise ValueError(f"Unsupported script provider: {provider}")


def _write_pcm_wav(pcm_bytes: bytes, out_path: Path, sample_rate: int = 24000) -> None:
    with wave.open(str(out_path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm_bytes)


_EXHAUSTED_TTS_SLOTS: set[tuple[int, str]] = set()


def _gemini_tts_keys() -> list[str]:
    """Collect configured Gemini API keys (never logged or printed)."""
    keys: list[str] = []
    single = os.environ.get("GEMINI_API_KEY", "").strip()
    if single:
        keys.append(single)
    for idx in range(2, 10):
        val = os.environ.get(f"GEMINI_API_KEY_{idx}", "").strip()
        if val and val not in keys:
            keys.append(val)
    extra = os.environ.get("GEMINI_API_KEYS", "")
    for part in extra.split(","):
        val = part.strip()
        if val and val not in keys:
            keys.append(val)
    if not keys:
        raise KeyError("GEMINI_API_KEY")
    return keys


def _gemini_tts_models() -> list[str]:
    primary = os.environ.get("GEMINI_TTS_MODEL", "gemini-2.5-flash-preview-tts").strip()
    models = [primary]
    for fallback in ("gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"):
        if fallback not in models:
            models.append(fallback)
    return models


def synthesize_tts(
    provider: str,
    lines: list[dict[str, str]],
    out_path: Path,
    single_voice: str | None = None,
) -> None:
    out_path.parent.mkdir(parents=True, exist_ok=True)

    if provider == "gemini":
        keys = _gemini_tts_keys()
        models = _gemini_tts_models()
        if single_voice:
            spoken = " ".join(line["text"] for line in lines)
            prompt = (
                "Read this naturally as a crisp, confident third-person sports and gaming narrator "
                "with subtle dry humor and smooth, effortless pacing:\n\n"
                f"{spoken}"
            )
            speech_config = {
                "voiceConfig": {"prebuiltVoiceConfig": {"voiceName": single_voice}}
            }
        else:
            dialogue = "\n".join(f"{line['speaker']}: {line['text']}" for line in lines)
            prompt = (
                "Read the following two-host esports shoutcaster dialogue with natural energy, "
                "good timing, and consistent voices throughout:\n\n"
                f"{dialogue}"
            )
            speech_config = {
                "multiSpeakerVoiceConfig": {
                    "speakerVoiceConfigs": [
                        {"speaker": "HOST_A", "voiceConfig": {"prebuiltVoiceConfig": {"voiceName": "Puck"}}},
                        {"speaker": "HOST_B", "voiceConfig": {"prebuiltVoiceConfig": {"voiceName": "Fenrir"}}},
                    ]
                }
            }
        payload = {
            "contents": [{"parts": [{"text": prompt}]}],
            "generationConfig": {
                "responseModalities": ["AUDIO"],
                "speechConfig": speech_config,
            },
        }
        last_err: Exception | None = None
        for model in models:
            for key_idx, api_key in enumerate(keys, start=1):
                slot = (key_idx, model)
                if slot in _EXHAUSTED_TTS_SLOTS:
                    continue
                url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
                r = requests.post(url, headers={"x-goog-api-key": api_key}, json=payload, timeout=120)
                if r.status_code == 429:
                    body = r.text
                    if "PerDay" in body or "per day" in body.lower():
                        _EXHAUSTED_TTS_SLOTS.add(slot)
                        print(f"  [TTS] key#{key_idx} {model} daily cap reached — rotating", flush=True)
                    else:
                        print(f"  [TTS] key#{key_idx} {model} rate-limited (429) — rotating", flush=True)
                    last_err = requests.HTTPError(f"429 on key#{key_idx} {model}", response=r)
                    continue
                r.raise_for_status()
                b64 = r.json()["candidates"][0]["content"]["parts"][0]["inlineData"]["data"]
                pcm = base64.b64decode(b64)
                _write_pcm_wav(pcm, out_path, sample_rate=24000)
                return
        if last_err:
            raise last_err
        raise RuntimeError("All Gemini TTS key/model slots are exhausted for today")

    if provider == "openai":
        from openai import OpenAI

        client = OpenAI(api_key=os.environ["OPENAI_API_KEY"])
        model = os.environ.get("OPENAI_TTS_MODEL", "gpt-4o-mini-tts")
        voices = {"HOST_A": "ash", "HOST_B": "ballad"}
        combined = bytearray()
        with tempfile.TemporaryDirectory() as tmp:
            for i, line in enumerate(lines):
                voice = voices.get(line["speaker"], "ash")
                seg = Path(tmp) / f"seg_{i}.pcm"
                with client.audio.speech.with_streaming_response.create(
                    model=model,
                    voice=voice,
                    input=line["text"],
                    instructions=(
                        "Speak like an energized live esports shoutcaster — excited, punchy, "
                        "dramatic, reacting in real time with dynamic rhythm."
                    ),
                    response_format="pcm",
                ) as resp:
                    resp.stream_to_file(seg)
                combined.extend(seg.read_bytes())
                combined.extend(b"\x00\x00" * 3600)  # 0.15s breath gap at 24kHz mono s16le
        _write_pcm_wav(bytes(combined), out_path, sample_rate=24000)
        return

    if provider == "kokoro":
        from openai import OpenAI

        base_url = os.environ.get("TTS_BASE_URL", "http://localhost:8880/v1")
        client = OpenAI(base_url=base_url, api_key="not-needed")
        voices = {"HOST_A": "am_adam", "HOST_B": "af_heart"}
        full_text = " ".join(line["text"] for line in lines)
        with client.audio.speech.with_streaming_response.create(
            model="kokoro",
            voice=voices["HOST_A"],
            input=full_text,
            response_format="mp3",
        ) as resp:
            resp.stream_to_file(out_path)
        return

    raise ValueError(f"Unsupported TTS provider: {provider}")


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate expressive 2-host Robocode commentary.")
    parser.add_argument("--left", required=True)
    parser.add_argument("--right", required=True)
    parser.add_argument("--results", type=Path, help="Path to results.csv")
    parser.add_argument("--telemetry", type=Path, help="Path to telemetry.log")
    parser.add_argument("--context", default="Best-of-5 exhibition showdown.")
    parser.add_argument("--script-provider", choices=["gemini", "openai", "ollama"], default="gemini")
    parser.add_argument("--tts-provider", choices=["gemini", "openai", "kokoro"], default="gemini")
    parser.add_argument("--script-file", type=Path, help="Skip LLM and read existing JSON script")
    parser.add_argument("--single-voice", help="Optional single Gemini prebuilt voice name (e.g. Puck) for consistent narration")
    parser.add_argument("--out", type=Path, required=True, help="Output audio path (.wav or .mp3)")
    parser.add_argument("--save-script", type=Path, help="Optional path to save generated script JSON")
    args = parser.parse_args()

    if args.script_file:
        lines = json.loads(args.script_file.read_text(encoding="utf-8"))
    else:
        results_text = args.results.read_text(encoding="utf-8", errors="ignore") if args.results and args.results.exists() else "No results.csv provided."
        stats = parse_telemetry_stats(args.telemetry)
        user_prompt = (
            f"MATCHUP: {args.left} vs {args.right}\n"
            f"CONTEXT: {args.context}\n"
            f"RESULTS:\n{results_text.strip()}\n"
            f"TELEMETRY STATS: {json.dumps(stats)}"
        )
        lines = generate_script(args.script_provider, user_prompt)
        if args.save_script:
            args.save_script.parent.mkdir(parents=True, exist_ok=True)
            args.save_script.write_text(json.dumps(lines, indent=2), encoding="utf-8")
            print(f"Saved script: {args.save_script}")

    synthesize_tts(args.tts_provider, lines, args.out, single_voice=args.single_voice)
    print(f"Saved commentary audio: {args.out}")


if __name__ == "__main__":
    main()
