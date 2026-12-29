#!/usr/bin/env python3
"""Assemble dual-format (16:9 YouTube & 9:16 Short/X) Robocode AI episodes via FFmpeg.

Stitches:
  1. Optional reusable intro bumper (assets/intro_bumper.mp4)
  2. Programmatic fighting-game VS card (via render_vs_card.py)
  3. Cropped & arcade-framed Robocode battle capture with fighter portrait sidebars/banners
  4. Optional commentary audio track (mixed cleanly over the gameplay segment)

Usage:
  uv run --with pillow python video/assemble_video.py \
    --battle-video arena/latest_battle.mp4 \
    --left YiCoder_9b --right DeepseekCoder_6_7b \
    --trim-start 6 \
    --out-dir video/out
"""

from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageOps

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "video"))

from render_vs_card import (  # noqa: E402
    BG_DARK,
    GOLD,
    LEFT_ACCENT,
    RIGHT_ACCENT,
    WHITE,
    is_interesting_match,
    load_fighter_image,
    load_font,
    load_stats,
    parse_results_csv,
    pretty_name,
    render_card_16x9,
    render_card_9x16,
    render_scoreboard_16x9,
    render_scoreboard_9x16,
    render_strategy_card_16x9,
)


def require_ffmpeg() -> None:
    if not shutil.which("ffmpeg"):
        raise RuntimeError("ffmpeg is required on PATH to assemble videos.")


def run_cmd(cmd: list[str]) -> None:
    subprocess.run(cmd, check=True)


def make_arena_backdrop_16x9(left: str, right: str, title: str, out_path: Path) -> None:
    """Create a 1920x1080 arcade frame with fighter portraits flanking the center arena."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw = ImageDraw.Draw(canvas)

    # Top title bar
    draw.rectangle([0, 0, w, 92], fill=(8, 10, 18, 255))
    draw.rectangle([0, 90, w, 94], fill=(*GOLD, 255))
    draw.text((w / 2, 46), title.upper(), font=load_font("condensed", 46), fill=GOLD, anchor="mm")

    # Side portrait cards (center area x=310..1610 is reserved for the cropped 912x664 battle scaled to ~1280x932)
    l_port = load_fighter_image(left, (270, 270))
    r_port = load_fighter_image(right, (270, 270))
    canvas.paste(l_port, (20, 340))
    canvas.paste(r_port, (w - 290, 340))

    draw.rectangle([18, 338, 292, 612], outline=LEFT_ACCENT, width=4)
    draw.rectangle([w - 292, 338, w - 18, 612], outline=RIGHT_ACCENT, width=4)

    draw.text((155, 650), pretty_name(left), font=load_font("condensed", 28 if len(pretty_name(left)) > 14 else 34), fill=WHITE, anchor="mm")
    draw.text((155, 688), "PLAYER 1", font=load_font("bold", 20), fill=LEFT_ACCENT, anchor="mm")

    draw.text((w - 155, 650), pretty_name(right), font=load_font("condensed", 28 if len(pretty_name(right)) > 14 else 34), fill=WHITE, anchor="mm")
    draw.text((w - 155, 688), "PLAYER 2", font=load_font("bold", 20), fill=RIGHT_ACCENT, anchor="mm")

    canvas.convert("RGB").save(out_path)


def make_arena_backdrop_9x16(left: str, right: str, title: str, out_path: Path) -> None:
    """Create a 1080x1920 vertical frame with fighters above/below the centered battlefield."""
    w, h = 1080, 1920
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 150], fill=(8, 10, 18, 255))
    draw.rectangle([0, 148, w, 154], fill=(*GOLD, 255))
    draw.text((w / 2, 74), title.upper(), font=load_font("condensed", 54), fill=GOLD, anchor="mm")

    # Top fighter banner (y=200..470)
    l_port = load_fighter_image(left, (230, 230))
    canvas.paste(l_port, (90, 210))
    draw.rectangle([88, 208, 322, 442], outline=LEFT_ACCENT, width=4)
    draw.text((660, 295), pretty_name(left), font=load_font("condensed", 56), fill=WHITE, anchor="mm")
    draw.text((660, 360), "PLAYER 1", font=load_font("bold", 28), fill=LEFT_ACCENT, anchor="mm")

    # Bottom fighter banner (y=1470..1740)
    r_port = load_fighter_image(right, (230, 230))
    canvas.paste(r_port, (w - 320, 1480))
    draw.rectangle([w - 322, 1478, w - 88, 1712], outline=RIGHT_ACCENT, width=4)
    draw.text((420, 1565), pretty_name(right), font=load_font("condensed", 56), fill=WHITE, anchor="mm")
    draw.text((420, 1630), "PLAYER 2", font=load_font("bold", 28), fill=RIGHT_ACCENT, anchor="mm")

    canvas.convert("RGB").save(out_path)


def image_to_clip(
    img_path: Path,
    out_mp4: Path,
    duration: float,
    size: str,
    fps: int = 30,
    audio_path: Path | None = None,
    lead_in: float = 0.15,
    tail_pad: float = 0.25,
) -> None:
    w, h = size.split("x")
    if audio_path and audio_path.exists():
        audio_dur = probe_duration(audio_path)
        clip_dur = max(duration, lead_in + audio_dur + tail_pad)
        delay_ms = int(lead_in * 1000)
        run_cmd([
            "ffmpeg", "-y", "-loglevel", "error",
            "-loop", "1", "-t", f"{clip_dur:.3f}", "-i", str(img_path),
            "-i", str(audio_path),
            "-filter_complex", (
                f"[1:a]loudnorm=I=-16:TP=-1.5:LRA=11,"
                f"aformat=sample_rates=44100:channel_layouts=stereo,"
                f"adelay={delay_ms}|{delay_ms},apad=whole_dur={clip_dur:.3f}[aout]"
            ),
            "-vf", f"scale={w}:{h},setsar=1,fps={fps},format=yuv420p",
            "-map", "0:v:0", "-map", "[aout]",
            "-c:v", "libx264", "-preset", "medium", "-crf", "17",
            "-c:a", "aac", "-b:a", "192k", "-t", f"{clip_dur:.3f}",
            str(out_mp4),
        ])
    else:
        run_cmd([
            "ffmpeg", "-y", "-loglevel", "error",
            "-loop", "1", "-t", str(duration), "-i", str(img_path),
            "-f", "lavfi", "-t", str(duration), "-i", "anullsrc=r=44100:cl=stereo",
            "-vf", f"scale={w}:{h},setsar=1,fps={fps},format=yuv420p",
            "-c:v", "libx264", "-preset", "medium", "-crf", "17",
            "-c:a", "aac", "-b:a", "128k", "-shortest",
            str(out_mp4),
        ])


def normalize_bumper(bumper_path: Path, out_mp4: Path, size: str, fps: int = 30) -> None:
    w, h = size.split("x")
    run_cmd([
        "ffmpeg", "-y", "-loglevel", "error",
        "-i", str(bumper_path),
        "-f", "lavfi", "-t", "5", "-i", "anullsrc=r=44100:cl=stereo",
        "-vf", f"scale={w}:{h}:force_original_aspect_ratio=increase,crop={w}:{h},setsar=1,fps={fps},format=yuv420p",
        "-c:v", "libx264", "-preset", "veryfast", "-crf", "21",
        "-c:a", "aac", "-b:a", "128k", "-shortest",
        str(out_mp4),
    ])


def build_battle_segment(
    battle_video: Path,
    backdrop_path: Path,
    out_mp4: Path,
    crop: str,
    overlay_size: str,
    overlay_pos: str,
    trim_start: float = 0.0,
    max_duration: float | None = None,
    commentary_audio: Path | None = None,
    fps: int = 30,
    lead_in: float = 0.20,
    tail_pad: float = 0.30,
) -> None:
    ow, oh = overlay_size.split("x")
    raw_dur = probe_duration(battle_video)
    vid_dur = max(1.0, raw_dur - trim_start)
    if max_duration:
        vid_dur = min(vid_dur, max_duration)

    hold_extra = 0.0
    if commentary_audio and commentary_audio.exists():
        needed = lead_in + probe_duration(commentary_audio) + tail_pad
        if needed > vid_dur:
            hold_extra = needed - vid_dur
    total_dur = vid_dur + hold_extra

    cmd = ["ffmpeg", "-y", "-loglevel", "error", "-loop", "1", "-t", f"{total_dur:.3f}", "-i", str(backdrop_path)]
    if trim_start > 0:
        cmd += ["-ss", str(trim_start)]
    cmd += ["-t", f"{vid_dur:.3f}", "-i", str(battle_video)]

    if commentary_audio and commentary_audio.exists():
        delay_ms = int(lead_in * 1000)
        cmd += ["-i", str(commentary_audio)]
        audio_filter = (
            f"[2:a]aformat=sample_rates=44100:channel_layouts=stereo,"
            f"adelay={delay_ms}|{delay_ms},apad=whole_dur={total_dur:.3f}[outa]"
        )
    else:
        cmd += ["-f", "lavfi", "-t", f"{total_dur:.3f}", "-i", "anullsrc=r=44100:cl=stereo"]
        audio_filter = "[2:a]aformat=sample_rates=44100:channel_layouts=stereo[outa]"

    tpad_stage = f",tpad=stop_mode=clone:stop_duration={hold_extra:.3f}" if hold_extra > 0 else ""
    filter_complex = (
        f"[1:v]crop={crop},scale={ow}:{oh}:flags=lanczos,setsar=1,fps={fps}{tpad_stage}[battle];"
        f"[0:v][battle]overlay={overlay_pos}:shortest=1,format=yuv420p[outv];"
        f"{audio_filter}"
    )
    cmd += [
        "-filter_complex", filter_complex,
        "-map", "[outv]", "-map", "[outa]",
        "-c:v", "libx264", "-preset", "medium", "-crf", "15",
        "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.2",
        "-c:a", "aac", "-b:a", "192k",
        "-t", f"{total_dur:.3f}",
        str(out_mp4),
    ]
    run_cmd(cmd)


def probe_duration(path: Path) -> float:
    out = subprocess.check_output(
        [
            "ffprobe", "-v", "error",
            "-show_entries", "format=duration",
            "-of", "default=noprint_wrappers=1:nokey=1",
            str(path),
        ],
        text=True,
    ).strip()
    return float(out)


def xfade_segments(segments: list[Path], out_mp4: Path, transition: str = "fadeblack", fade_dur: float = 0.5) -> None:
    """Stitch video segments with smooth xfade transitions and drift-free exact-offset audio.

    Using chained acrossfade across many AAC segments introduces ~0.3-0.5s of
    cumulative audio drift per join. Instead, we place each segment's audio at
    the exact millisecond its video segment begins using adelay + amix.
    """
    if len(segments) == 1:
        shutil.copy(segments[0], out_mp4)
        return

    durations = [probe_duration(s) for s in segments]
    cmd = ["ffmpeg", "-y", "-loglevel", "error"]
    for seg in segments:
        cmd += ["-i", str(seg)]

    filter_parts: list[str] = []
    starts: list[float] = [0.0]
    for i in range(len(segments)):
        filter_parts.append(f"[{i}:v]fps=30,format=yuv420p,settb=AVTB[v{i}]")

    cur_v = "[v0]"
    elapsed = durations[0]
    for i in range(1, len(segments)):
        actual_fade = min(fade_dur, durations[i - 1] * 0.4, durations[i] * 0.4)
        offset = max(0.0, elapsed - actual_fade)
        starts.append(offset)
        next_v = f"[vx{i}]"
        filter_parts.append(
            f"{cur_v}[v{i}]xfade=transition={transition}:duration={actual_fade:.3f}:offset={offset:.3f}{next_v}"
        )
        cur_v = next_v
        elapsed = offset + durations[i]

    audio_labels: list[str] = []
    for i, start_s in enumerate(starts):
        delay_ms = int(round(start_s * 1000))
        lbl = f"[a{i}]"
        filter_parts.append(
            f"[{i}:a]aformat=sample_rates=44100:channel_layouts=stereo,"
            f"adelay={delay_ms}|{delay_ms},apad=whole_dur={elapsed:.3f}{lbl}"
        )
        audio_labels.append(lbl)

    filter_parts.append(
        f"{''.join(audio_labels)}amix=inputs={len(audio_labels)}:duration=first:dropout_transition=0:normalize=0[aout]"
    )

    cmd += [
        "-filter_complex", ";".join(filter_parts),
        "-map", cur_v, "-map", "[aout]",
        "-t", f"{elapsed:.3f}",
        "-c:v", "libx264", "-preset", "medium", "-crf", "15",
        "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.2",
        "-c:a", "aac", "-b:a", "192k",
        "-movflags", "+faststart",
        str(out_mp4),
    ]
    run_cmd(cmd)


def main() -> None:
    require_ffmpeg()
    parser = argparse.ArgumentParser(description="Assemble 16:9 and 9:16 Robocode AI videos.")
    parser.add_argument("--battle-video", type=Path, required=True)
    parser.add_argument("--left", required=True)
    parser.add_argument("--right", required=True)
    parser.add_argument("--title", default="ROBOCODE AI ARENA")
    parser.add_argument("--subtitle", default="BEST OF 5  •  AI CODING SHOWDOWN")
    parser.add_argument("--bumper", type=Path, default=ROOT / "assets" / "intro_bumper.mp4")
    parser.add_argument("--vs-audio", type=Path, help="Optional announcer intro audio played over the VS card")
    parser.add_argument("--results", type=Path, help="Optional results.csv for the end scoreboard card")
    parser.add_argument("--battle-log", type=Path, help="Optional battle.log / telemetry.log to reject disabled/crashed bots")
    parser.add_argument("--audio", type=Path, help="Optional commentary audio track")
    parser.add_argument("--crop", default="912:664:0:0", help="FFmpeg crop for raw Xvfb battle capture")
    parser.add_argument("--trim-start", type=float, default=0.0, help="Seconds to trim from start of battle video")
    parser.add_argument("--trim-end", type=float, default=0.0, help="Seconds to trim from end of battle video (e.g. cut tiny Java dialog)")
    parser.add_argument("--short-duration", type=float, default=50.0, help="Max battle seconds for 9:16 Short")
    parser.add_argument("--scoreboard-duration", type=float, default=5.0, help="Seconds to hold final scoreboard card")
    parser.add_argument("--transition", default="fadeblack", help="FFmpeg xfade transition style")
    parser.add_argument("--fade-duration", type=float, default=0.5, help="Transition duration in seconds")
    parser.add_argument("--strategy-json", type=Path, help="Optional JSON file with {'left': [...], 'right': [...]} strategy bullets for 16:9")
    parser.add_argument("--strategy-audio", type=Path, help="Optional narration audio for the Strategy Breakdown card")
    parser.add_argument("--strategy-duration", type=float, default=5.0, help="Min seconds to show strategy card in 16:9")
    parser.add_argument("--scoreboard-audio", type=Path, help="Optional post-match recap audio played over the Final Scoreboard card")
    parser.add_argument("--intro-card", type=Path, help="Optional Pilot/explainer PNG shown before VS card")
    parser.add_argument("--intro-audio", type=Path, help="Optional narration audio for intro card")
    parser.add_argument("--outro-card", type=Path, help="Optional CTA end card PNG shown after Scoreboard")
    parser.add_argument("--outro-audio", type=Path, help="Optional narration audio for CTA end card")
    parser.add_argument("--bgm", type=Path, help="Optional continuous background music MP3 mixed softly under entire episode")
    parser.add_argument("--bgm-volume", type=float, default=0.18, help="Relative BGM volume (default 0.18)")
    parser.add_argument("--min-damage", type=int, default=0, help="Skip rendering if total bullet+ram damage is below this (e.g. 20 to skip duds)")
    parser.add_argument("--out-dir", type=Path, default=ROOT / "video" / "out")
    args = parser.parse_args()

    args.out_dir.mkdir(parents=True, exist_ok=True)
    stats = load_stats()
    results_rows = parse_results_csv(args.results)
    if args.min_damage > 0 and results_rows and not is_interesting_match(results_rows, args.min_damage, args.battle_log):
        print(f"Skipping dud/disabled match (total bullet+ram damage < {args.min_damage} or bot disabled).")
        return
    raw_duration = probe_duration(args.battle_video)
    battle_max_16 = max(1.0, raw_duration - args.trim_start - args.trim_end) if args.trim_end > 0 else None
    battle_max_9 = min(args.short_duration, battle_max_16) if battle_max_16 else args.short_duration

    with tempfile.TemporaryDirectory() as tmpdir:
        tmp = Path(tmpdir)

        # Render VS cards, arena backdrops, and end scoreboard cards
        vs_16 = tmp / "vs_16.png"
        vs_9 = tmp / "vs_9.png"
        render_card_16x9(args.left, args.right, args.title, args.subtitle, stats).save(vs_16)
        render_card_9x16(args.left, args.right, args.title, args.subtitle, stats).save(vs_9)

        sb_16 = tmp / "sb_16.png"
        sb_9 = tmp / "sb_9.png"
        render_scoreboard_16x9(args.left, args.right, args.subtitle, results_rows).save(sb_16)
        render_scoreboard_9x16(args.left, args.right, args.subtitle, results_rows).save(sb_9)

        bg_16 = tmp / "bg_16.png"
        bg_9 = tmp / "bg_9.png"
        make_arena_backdrop_16x9(args.left, args.right, args.title, bg_16)
        make_arena_backdrop_9x16(args.left, args.right, args.title, bg_9)

        # Build 16:9 segments
        segs_16: list[Path] = []
        if args.bumper and args.bumper.exists():
            bumper_16 = tmp / "bumper_16.mp4"
            normalize_bumper(args.bumper, bumper_16, "1920x1080")
            segs_16.append(bumper_16)
        if args.intro_card and args.intro_card.exists():
            intro_16_mp4 = tmp / "intro_16.mp4"
            image_to_clip(args.intro_card, intro_16_mp4, 4.0, "1920x1080", audio_path=args.intro_audio)
            segs_16.append(intro_16_mp4)
        vs_16_mp4 = tmp / "vs_16.mp4"
        image_to_clip(vs_16, vs_16_mp4, 3.5, "1920x1080", audio_path=args.vs_audio)
        segs_16.append(vs_16_mp4)
        if args.strategy_json and args.strategy_json.exists():
            import json as _json
            strat = _json.loads(args.strategy_json.read_text(encoding="utf-8"))
            strat_16 = tmp / "strat_16.png"
            render_strategy_card_16x9(
                args.left, args.right,
                strat.get("left", ["No strategy summary provided."]),
                strat.get("right", ["No strategy summary provided."]),
            ).save(strat_16)
            strat_16_mp4 = tmp / "strat_16.mp4"
            image_to_clip(strat_16, strat_16_mp4, args.strategy_duration, "1920x1080", audio_path=args.strategy_audio)
            segs_16.append(strat_16_mp4)
        battle_16 = tmp / "battle_16.mp4"
        build_battle_segment(
            args.battle_video, bg_16, battle_16,
            crop=args.crop, overlay_size="1260x918", overlay_pos="330:128",
            trim_start=args.trim_start, max_duration=battle_max_16,
            commentary_audio=args.audio,
        )
        segs_16.append(battle_16)
        sb_16_mp4 = tmp / "sb_16.mp4"
        image_to_clip(sb_16, sb_16_mp4, args.scoreboard_duration, "1920x1080", audio_path=args.scoreboard_audio)
        segs_16.append(sb_16_mp4)
        if args.outro_card and args.outro_card.exists():
            outro_16_mp4 = tmp / "outro_16.mp4"
            image_to_clip(args.outro_card, outro_16_mp4, 4.0, "1920x1080", audio_path=args.outro_audio)
            segs_16.append(outro_16_mp4)
        out_16 = args.out_dir / f"{args.left}_vs_{args.right}_episode_16x9.mp4"
        xfade_segments(segs_16, out_16, transition=args.transition, fade_dur=args.fade_duration)
        if args.bgm and args.bgm.exists():
            mixed_16 = tmp / "mixed_16.mp4"
            dur_16 = probe_duration(out_16)
            run_cmd([
                "ffmpeg", "-y", "-loglevel", "error",
                "-i", str(out_16),
                "-stream_loop", "-1", "-i", str(args.bgm),
                "-filter_complex", (
                    f"[1:a]volume={args.bgm_volume:.3f},afade=t=in:st=0:d=1.0,afade=t=out:st={max(0.0, dur_16-2.0):.3f}:d=2.0[bgm];"
                    "[0:a][bgm]amix=inputs=2:duration=first:dropout_transition=0:normalize=0[aout]"
                ),
                "-map", "0:v:0", "-map", "[aout]",
                "-c:v", "copy", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart",
                str(mixed_16),
            ])
            shutil.move(str(mixed_16), str(out_16))

        # Build 9:16 segments
        segs_9: list[Path] = []
        vs_9_mp4 = tmp / "vs_9.mp4"
        image_to_clip(vs_9, vs_9_mp4, 2.5, "1080x1920", audio_path=args.vs_audio)
        segs_9.append(vs_9_mp4)
        battle_9 = tmp / "battle_9.mp4"
        build_battle_segment(
            args.battle_video, bg_9, battle_9,
            crop=args.crop, overlay_size="1040x758", overlay_pos="20:580",
            trim_start=args.trim_start, max_duration=battle_max_9,
            commentary_audio=args.audio,
        )
        segs_9.append(battle_9)
        sb_9_mp4 = tmp / "sb_9.mp4"
        image_to_clip(sb_9, sb_9_mp4, min(args.scoreboard_duration, 4.0), "1080x1920")
        segs_9.append(sb_9_mp4)
        out_9 = args.out_dir / f"{args.left}_vs_{args.right}_short_9x16.mp4"
        xfade_segments(segs_9, out_9, transition=args.transition, fade_dur=args.fade_duration)

    print(f"Saved 16:9 episode: {out_16}")
    print(f"Saved 9:16 short:   {out_9}")


if __name__ == "__main__":
    main()
