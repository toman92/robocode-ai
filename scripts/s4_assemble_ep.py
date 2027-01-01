#!/usr/bin/env python3
"""Season 4 episode assembler: optional 8-bot bracket draw, 5 evolving rounds, R1->R5 evolution card, and 100-round decider bar chart."""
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
import render_vs_card as rv


def render_s4_bracket_card_16x9(draw_data: dict, title: str, subtitle: str, out_png: Path) -> None:
    """Render all 4 Quarter-Final fixtures of the 8-bot Season 4 bracket."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*rv.BG_DARK, 255))
    rv.draw_grid(canvas, step=64, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 130], fill=(8, 10, 18, 255))
    draw.rectangle([0, 128, w, 134], fill=(*rv.GOLD, 255))
    rv.draw_text_with_shadow(draw, (w / 2, 65), title.upper(), rv.load_font("condensed", 64), rv.GOLD, stroke_width=3)
    rv.draw_text_with_shadow(draw, (w / 2, 174), subtitle, rv.load_font("bold", 26), rv.MUTED, shadow_offset=2)

    qfs = list(draw_data["quarter_finals"].items())
    for idx, (label, (left, right)) in enumerate(qfs):
        col = idx % 2
        row = idx // 2
        bx = 90 + col * 890
        by = 230 + row * 345
        bw, bh = 850, 305
        accent = rv.GOLD if idx == 0 else rv.LEFT_ACCENT
        draw.rounded_rectangle([bx, by, bx + bw, by + bh], radius=20, fill=(16, 20, 34, 240), outline=accent, width=4)
        lbl = f"{label}  (UP NEXT)" if idx == 0 else label
        draw.text((bx + bw / 2, by + 36), lbl, font=rv.load_font("bold", 24), fill=accent, anchor="mm")

        lp = rv.load_fighter_image(left, (150, 150))
        rp = rv.load_fighter_image(right, (150, 150))
        canvas.paste(lp, (bx + 42, by + 76))
        canvas.paste(rp, (bx + bw - 192, by + 76))
        draw.rectangle([bx + 40, by + 74, bx + 194, by + 228], outline=rv.LEFT_ACCENT, width=3)
        draw.rectangle([bx + bw - 194, by + 74, bx + bw - 40, by + 228], outline=rv.RIGHT_ACCENT, width=3)

        draw.text((bx + bw / 2, by + 135), "VS", font=rv.load_font("condensed", 46), fill=rv.GOLD, anchor="mm")
        draw.text((bx + 117, by + 260), rv.pretty_name(left), font=rv.load_font("condensed", 28), fill=rv.WHITE, anchor="mm")
        draw.text((bx + bw - 117, by + 260), rv.pretty_name(right), font=rv.load_font("condensed", 28), fill=rv.WHITE, anchor="mm")

    rv.draw_text_with_shadow(
        draw, (w / 2, h - 68),
        "5 RECORDED EVOLVING ROUNDS  •  100-ROUND HEADLESS DECIDER",
        rv.load_font("bold", 28), rv.WHITE, shadow_offset=2,
    )
    canvas.convert("RGB").save(out_png)


def render_evolution_card_16x9(
    left: str,
    right: str,
    evo_bullets: dict[str, list[str]],
    subtitle: str,
    out_png: Path,
) -> None:
    """Render Round 1 -> Round 5 evolution highlights side-by-side."""
    rv.render_strategy_card_16x9(
        left=left,
        right=right,
        left_bullets=evo_bullets["left"],
        right_bullets=evo_bullets["right"],
        subtitle=subtitle,
    ).save(out_png)


def render_decider_100_card_16x9(
    left: str,
    right: str,
    decider: dict,
    title: str,
    subtitle: str,
    out_png: Path,
) -> None:
    """Render the dramatic 100-round headless decider bar-chart breakdown."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*rv.BG_DARK, 255))
    rv.draw_grid(canvas, step=64, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 130], fill=(8, 10, 18, 255))
    draw.rectangle([0, 128, w, 134], fill=(*rv.GOLD, 255))
    rv.draw_text_with_shadow(draw, (w / 2, 65), title.upper(), rv.load_font("condensed", 62), rv.GOLD, stroke_width=3)
    rv.draw_text_with_shadow(draw, (w / 2, 178), subtitle, rv.load_font("bold", 26), rv.MUTED, shadow_offset=2)

    res = decider["results"]
    lw, rw = res[left]["won"], res[right]["won"]
    total_r = max(1, lw + rw)
    winner = decider["winner"]

    # Fighter portraits & big round counts
    for side, bot, cx, accent, wins in [
        ("left", left, 320, rv.LEFT_ACCENT, lw),
        ("right", right, w - 320, rv.RIGHT_ACCENT, rw),
    ]:
        port = rv.load_fighter_image(bot, (220, 220))
        canvas.paste(port, (cx - 110, 230))
        outline = rv.GOLD if bot == winner else accent
        draw.rectangle([cx - 113, 227, cx + 113, 453], outline=outline, width=6 if bot == winner else 3)
        draw.text((cx, 495), rv.pretty_name(bot), font=rv.load_font("condensed", 42), fill=rv.WHITE, anchor="mm")
        tag = "WINNER — ADVANCES!" if bot == winner else "ELIMINATED"
        draw.text((cx, 538), tag, font=rv.load_font("bold", 22), fill=rv.GOLD if bot == winner else rv.MUTED, anchor="mm")
        draw.text((cx, 620), f"{wins}W", font=rv.load_font("condensed", 96), fill=rv.GOLD if bot == winner else accent, anchor="mm")

    # 100-round tug-of-war bar
    bar_x1, bar_y1, bar_x2, bar_y2 = 470, 325, w - 470, 415
    bar_w = bar_x2 - bar_x1
    left_w = int(bar_w * lw / total_r)
    draw.rounded_rectangle([bar_x1 - 4, bar_y1 - 4, bar_x2 + 4, bar_y2 + 4], radius=16, fill=(20, 26, 40, 255), outline=rv.GOLD, width=3)
    if left_w > 0:
        draw.rectangle([bar_x1, bar_y1, bar_x1 + left_w, bar_y2], fill=rv.LEFT_ACCENT)
    if left_w < bar_w:
        draw.rectangle([bar_x1 + left_w, bar_y1, bar_x2, bar_y2], fill=rv.RIGHT_ACCENT)
    draw.text((w / 2, bar_y1 - 36), "100-ROUND HEADLESS DECIDER — ROUND WINS", font=rv.load_font("bold", 24), fill=rv.GOLD, anchor="mm")
    draw.text((w / 2, bar_y2 + 34), f"{lw}  —  {rw}", font=rv.load_font("condensed", 44), fill=rv.WHITE, anchor="mm")

    # Detailed comparison table
    tx1, ty1, tx2, ty2 = 220, 700, w - 220, 965
    draw.rounded_rectangle([tx1, ty1, tx2, ty2], radius=18, fill=(16, 20, 34, 240), outline=(80, 95, 130, 255), width=2)
    cols = [
        ("TOTAL SCORE", f"{res[left]['total']:,}", f"{res[right]['total']:,}"),
        ("AVG / ROUND", f"{res[left]['total']/100:.1f}", f"{res[right]['total']/100:.1f}"),
        ("BULLET DMG", f"{res[left]['bdmg']:,}", f"{res[right]['bdmg']:,}"),
        ("RAM DMG", f"{res[left]['rdmg']:,}", f"{res[right]['rdmg']:,}"),
        ("5R LIVE WINS", str(decider["evolve_5_round_wins"][left]), str(decider["evolve_5_round_wins"][right])),
    ]
    cw = (tx2 - tx1) / len(cols)
    for i, (hdr, lv, rval) in enumerate(cols):
        cx = tx1 + cw * (i + 0.5)
        draw.text((cx, ty1 + 42), hdr, font=rv.load_font("bold", 22), fill=rv.GOLD, anchor="mm")
        draw.text((cx, ty1 + 118), lv, font=rv.load_font("condensed", 44), fill=rv.LEFT_ACCENT, anchor="mm")
        draw.text((cx, ty1 + 190), rval, font=rv.load_font("condensed", 44), fill=rv.RIGHT_ACCENT, anchor="mm")
    draw.text((tx1 + 26, ty1 + 118), "L", font=rv.load_font("bold", 18), fill=rv.LEFT_ACCENT, anchor="lm")
    draw.text((tx1 + 26, ty1 + 190), "R", font=rv.load_font("bold", 18), fill=rv.RIGHT_ACCENT, anchor="lm")

    if decider.get("comeback"):
        rv.draw_text_with_shadow(draw, (w / 2, h - 62), "COMEBACK IN THE 100-ROUND DECIDER!", rv.load_font("condensed", 40), rv.GOLD, stroke_width=2)
    else:
        rv.draw_text_with_shadow(draw, (w / 2, h - 62), "FULL ROUND 1–5 JAVA DIFFS + ROUNDS_100.CSV ON GITHUB", rv.load_font("bold", 24), rv.MUTED, shadow_offset=2)

    canvas.convert("RGB").save(out_png)


def main() -> None:
    cfg = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
    if "stats" not in cfg:
        raise ValueError("Season 4 configs MUST include explicit spoiler-free pre-match 'stats'!")

    scratch = Path(cfg["scratch"])
    out_dir = Path(cfg["out_dir"])
    work = out_dir / "_work"
    out_dir.mkdir(parents=True, exist_ok=True)
    work.mkdir(parents=True, exist_ok=True)

    left, right = cfg["left"], cfg["right"]
    voice = cfg.get("voice", "Orus")
    decider = json.loads((scratch / "decider_100.json").read_text(encoding="utf-8"))

    # Copy metadata & token usage
    for fname in ("token_usage.json", "evolution_log.json", "decider_100.json", "rounds_100.csv"):
        src = scratch / fname
        if src.exists():
            shutil.copy2(src, out_dir / fname)

    # Synthesize TTS (multi-key + flash/pro failover in commentary.py)
    wavs: dict[str, Path] = {}
    for key, text in cfg["narration"].items():
        w = out_dir / f"{key}.wav"
        (out_dir / f"{key}.json").write_text(json.dumps({"text": text}, indent=2), encoding="utf-8")
        ae.tts_with_retry(text, w, voice=voice)
        wavs[key] = w

    stats = cfg["stats"]
    lead_in = 0.55
    bumper_mp4 = work / "00_bumper.mp4"
    av.normalize_bumper(REPO / "assets" / "intro_bumper.mp4", bumper_mp4, size="1920x1080", fps=30)
    segments: list[Path] = [bumper_mp4]

    if cfg.get("show_bracket"):
        draw_data = json.loads((REPO / "arena" / "s4_draw.json").read_text(encoding="utf-8"))
        b_png = work / "00a_bracket.png"
        render_s4_bracket_card_16x9(draw_data, "SEASON 4 OFFICIAL BRACKET", "8 Labs  •  Single Elimination  •  5 Evolving + 100-Round Decider", b_png)
        b_mp4 = work / "00a_bracket.mp4"
        av.image_to_clip(b_png, b_mp4, duration=max(6.0, lead_in + av.probe_duration(wavs["bracket"]) + 0.55), size="1920x1080", audio_path=wavs["bracket"], lead_in=lead_in)
        segments.append(b_mp4)

    vs_png = work / "vs_card.png"
    rv.render_card_16x9(left=left, right=right, title=cfg["vs_title"], subtitle=cfg["vs_subtitle"], stats=stats).save(vs_png)
    shutil.copy2(vs_png, out_dir / "thumbnail_16x9.png")
    vs_mp4 = work / "01_vs.mp4"
    av.image_to_clip(vs_png, vs_mp4, duration=max(4.5, lead_in + av.probe_duration(wavs["vs"]) + 0.55), size="1920x1080", audio_path=wavs["vs"], lead_in=lead_in)
    segments.append(vs_mp4)

    backdrop_png = work / "backdrop.png"
    av.make_arena_backdrop_16x9(left, right, cfg["arena_title"], backdrop_png)

    for r in range(1, 6):
        card_png = work / f"r{r}_card.png"
        rv.render_info_card_16x9(
            headline=f"ROUND {r}",
            subtitle=cfg["round_cards"][str(r)]["subtitle"],
            bullets=cfg["round_cards"][str(r)]["bullets"],
            footer=cfg["round_footer"],
        ).save(card_png)
        r_start_mp4 = work / f"r{r}_0_card.mp4"
        av.image_to_clip(card_png, r_start_mp4, duration=max(3.2, lead_in + av.probe_duration(wavs[f"r{r}_start"]) + 0.45), size="1920x1080", audio_path=wavs[f"r{r}_start"], lead_in=lead_in)

        raw_vid = scratch / f"round_{r}.mp4"
        crop = ae.auto_crop_box(raw_vid, sample_sec=7.0)
        trim_s = ae.detect_splash_end(raw_vid, crop)
        raw_dur = max(1.0, av.probe_duration(raw_vid) - trim_s)
        max_dur = cfg.get("round_max_dur", {}).get(str(r))
        if max_dur is not None:
            raw_dur = min(raw_dur, float(max_dur))
            print(f"  [TRIM/DUD] Round {r} capped at {raw_dur:.2f}s (fast-forward roast cut)", flush=True)
        r_vid_mp4 = work / f"r{r}_1_battle.mp4"
        early_off = 0.45
        mid_off = max(early_off + av.probe_duration(wavs[f"r{r}_early"]) + 0.55, raw_dur * 0.45)
        if max_dur is not None:
            # Cap playback cleanly while giving the roast commentary room to finish
            seg_dur = ae.build_round_segment(raw_vid, backdrop_png, r_vid_mp4, crop, wavs[f"r{r}_early"], wavs[f"r{r}_mid"], early_off, mid_off, trim_start=trim_s, max_video_dur=float(max_dur))
        else:
            seg_dur = ae.build_round_segment(raw_vid, backdrop_png, r_vid_mp4, crop, wavs[f"r{r}_early"], wavs[f"r{r}_mid"], early_off, mid_off, trim_start=trim_s)
        print(f"  Round {r}: trim={trim_s:.2f}s dur={seg_dur:.2f}s crop={crop}", flush=True)
        segments.extend([r_start_mp4, r_vid_mp4])

    evo_png = work / "08_evolution.png"
    render_evolution_card_16x9(left, right, cfg["evolution"], cfg["evolution_subtitle"], evo_png)
    evo_mp4 = work / "08_evolution.mp4"
    av.image_to_clip(evo_png, evo_mp4, duration=max(6.0, lead_in + av.probe_duration(wavs["evolution"]) + 0.6), size="1920x1080", audio_path=wavs["evolution"], lead_in=lead_in)

    dec_png = work / "09_decider_100.png"
    render_decider_100_card_16x9(left, right, decider, cfg["decider_title"], cfg["decider_subtitle"], dec_png)
    dec_mp4 = work / "09_decider_100.mp4"
    av.image_to_clip(dec_png, dec_mp4, duration=max(7.5, lead_in + av.probe_duration(wavs["decider"]) + 0.8), size="1920x1080", audio_path=wavs["decider"], lead_in=lead_in)

    outro_png = work / "10_outro.png"
    rv.render_info_card_16x9(headline=cfg["outro_headline"], subtitle=cfg["outro_subtitle"], bullets=cfg["outro_bullets"], footer=cfg["outro_footer"]).save(outro_png)
    outro_mp4 = work / "10_outro.mp4"
    av.image_to_clip(outro_png, outro_mp4, duration=max(5.5, lead_in + av.probe_duration(wavs["outro"]) + 0.7), size="1920x1080", audio_path=wavs["outro"], lead_in=lead_in)
    segments.extend([evo_mp4, dec_mp4, outro_mp4])

    raw_full = work / "full_no_bgm.mp4"
    av.xfade_segments(segments, raw_full, transition="fadeblack", fade_dur=0.28)
    final_mp4 = out_dir / f"{left}_vs_{right}_episode_16x9.mp4"
    ae.mix_bgm_and_loudnorm(raw_full, REPO / "assets" / "bgm.mp3", final_mp4, bgm_vol=0.20)

    vd = float(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(final_mp4)], text=True).strip())
    ad = float(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(final_mp4)], text=True).strip())
    print(f"DONE: {final_mp4} | video={vd:.2f}s audio={ad:.2f}s diff={abs(vd-ad):.3f}s", flush=True)
    shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
