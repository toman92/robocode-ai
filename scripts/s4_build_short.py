#!/usr/bin/env python3
"""Season 4 vertical 9:16 Short builder: R1 (before) + R5 (after) + 100-round decider reveal (<60s)."""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "video"))
sys.path.insert(0, "/home/tomanator/.gemini/antigravity-cli/brain/616c72cd-d0c2-4030-b3a8-aa3fefdc4955/scratch")

import assemble_ep as ae
import assemble_video as av
import build_shorts_all6 as bs
import render_vs_card as rv


def render_decider_100_card_9x16(left: str, right: str, decider: dict, title: str, out_png: Path) -> None:
    w, h = 1080, 1920
    canvas = Image.new("RGBA", (w, h), (*rv.BG_DARK, 255))
    rv.draw_grid(canvas, step=56, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 190], fill=(8, 10, 18, 255))
    draw.rectangle([0, 186, w, 194], fill=(*rv.GOLD, 255))
    rv.draw_text_with_shadow(draw, (w / 2, 95), title.upper(), rv.load_font("condensed", 60), rv.GOLD, stroke_width=3)

    res = decider["results"]
    lw, rw = res[left]["won"], res[right]["won"]
    winner = decider["winner"]
    total_r = max(1, lw + rw)

    draw.text((w / 2, 270), "100-ROUND HEADLESS DECIDER", font=rv.load_font("bold", 34), fill=rv.GOLD, anchor="mm")
    bx1, by1, bx2, by2 = 80, 325, w - 80, 415
    bw = bx2 - bx1
    left_w = int(bw * lw / total_r)
    draw.rounded_rectangle([bx1 - 4, by1 - 4, bx2 + 4, by2 + 4], radius=14, fill=(20, 26, 40, 255), outline=rv.GOLD, width=3)
    if left_w > 0:
        draw.rectangle([bx1, by1, bx1 + left_w, by2], fill=rv.LEFT_ACCENT)
    if left_w < bw:
        draw.rectangle([bx1 + left_w, by1, bx2, by2], fill=rv.RIGHT_ACCENT)
    draw.text((w / 2, 468), f"{lw}W  —  {rw}W", font=rv.load_font("condensed", 68), fill=rv.WHITE, anchor="mm")

    for idx, (bot, accent, wins) in enumerate([(left, rv.LEFT_ACCENT, lw), (right, rv.RIGHT_ACCENT, rw)]):
        ry = 560 + idx * 540
        port = rv.load_fighter_image(bot, (260, 260))
        outline = rv.GOLD if bot == winner else accent
        draw.rounded_rectangle([80, ry, w - 80, ry + 480], radius=24, fill=(16, 20, 34, 240), outline=outline, width=5 if bot == winner else 3)
        canvas.paste(port, (125, ry + 110))
        draw.rectangle([123, ry + 108, 387, ry + 372], outline=outline, width=4)
        draw.text((430, ry + 125), rv.pretty_name(bot), font=rv.load_font("condensed", 52), fill=rv.WHITE, anchor="lm")
        draw.text((430, ry + 195), "WINNER!" if bot == winner else "ELIMINATED", font=rv.load_font("bold", 28), fill=rv.GOLD if bot == winner else rv.MUTED, anchor="lm")
        draw.text((430, ry + 275), f"{wins} / 100 ROUNDS", font=rv.load_font("condensed", 52), fill=accent, anchor="lm")
        draw.text((430, ry + 340), f"{res[bot]['total']:,} PTS  •  {res[bot]['bdmg']:,} DMG", font=rv.load_font("bold", 26), fill=rv.MUTED, anchor="lm")

    foot = "COMEBACK!" if decider.get("comeback") else "FULL CODE + R1–R5 DIFFS ON GITHUB"
    rv.draw_text_with_shadow(draw, (w / 2, h - 120), foot, rv.load_font("bold", 34), rv.GOLD if decider.get("comeback") else rv.MUTED, shadow_offset=2)
    canvas.convert("RGB").save(out_png)


def main() -> None:
    cfg = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    if "stats" not in cfg:
        raise ValueError("Season 4 Short configs MUST include explicit spoiler-free pre-match 'stats'!")

    scratch = Path(cfg["scratch"])
    out_dir = Path(cfg["out_dir"])
    work = out_dir / "_short_work"
    work.mkdir(parents=True, exist_ok=True)
    left, right = cfg["left"], cfg["right"]
    decider = json.loads((scratch / "decider_100.json").read_text(encoding="utf-8"))

    vs_png = work / "vs_9x16.png"
    rv.render_card_9x16(left=left, right=right, title=cfg["short_title"], subtitle=cfg["short_subtitle"], stats=cfg["stats"]).save(vs_png)
    dec_png = work / "dec_9x16.png"
    render_decider_100_card_9x16(left, right, decider, cfg["short_decider_title"], dec_png)
    backdrop_png = work / "backdrop_9x16.png"
    av.make_arena_backdrop_9x16(left, right, cfg["short_arena_title"], backdrop_png)

    intro_wav = work / "intro_bumper.wav"
    av.run_cmd(["ffmpeg", "-y", "-loglevel", "error", "-i", str(REPO / "assets" / "intro_bumper.mp4"), "-vn", "-ar", "44100", "-ac", "2", "-t", "3.0", str(intro_wav)])
    vs_mp4 = work / "01_vs.mp4"
    av.image_to_clip(vs_png, vs_mp4, duration=3.0, size="1080x1920", audio_path=intro_wav, lead_in=0.0)

    segments = [vs_mp4]
    for r in cfg.get("short_rounds", [1, 5]):
        raw_vid = scratch / f"round_{r}.mp4"
        crop = ae.auto_crop_box(raw_vid, sample_sec=7.0)
        r_mp4 = work / f"r{r}.mp4"
        dur = bs.build_9x16_round_segment(raw_vid, backdrop_png, r_mp4, crop, out_dir / f"r{r}_early.wav", out_dir / f"r{r}_mid.wav")
        print(f"  Short R{r}: {dur:.2f}s crop={crop}", flush=True)
        segments.append(r_mp4)

    dec_mp4 = work / "09_decider.mp4"
    av.image_to_clip(dec_png, dec_mp4, duration=5.5, size="1080x1920", audio_path=out_dir / "decider.wav", lead_in=0.25)
    segments.append(dec_mp4)

    raw_full = work / "short_no_bgm.mp4"
    av.xfade_segments(segments, raw_full, transition="fadeblack", fade_dur=0.25)
    final_mp4 = out_dir / f"{left}_vs_{right}_short_9x16.mp4"
    ae.mix_bgm_and_loudnorm(raw_full, REPO / "assets" / "bgm.mp3", final_mp4, bgm_vol=0.22)

    vd = float(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(final_mp4)], text=True).strip())
    ad = float(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(final_mp4)], text=True).strip())
    print(f"SHORT DONE: {final_mp4.name} | video={vd:.2f}s audio={ad:.2f}s diff={abs(vd-ad):.3f}s", flush=True)
    shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
