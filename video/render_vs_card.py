#!/usr/bin/env python3
"""Render fighting-game style VS intro cards & thumbnails for Robocode AI matches.

Reads live win-rate and scoring stats from arena/global_stats.json and composites
cached mecha-tank fighter portraits from assets/fighters/<model>.png.

Usage:
  uv run --with pillow python video/render_vs_card.py \
    --left YiCoder_9b --right DeepseekCoder_6_7b \
    --title "CHAMPIONSHIP FINALS" --subtitle "BEST OF 5  •  TEMPLATE V11" \
    --out-dir video/out
"""

from __future__ import annotations

import argparse
import json
import os
import re
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps

ROOT = Path(__file__).resolve().parent.parent
STATS_PATH = ROOT / "arena" / "global_stats.json"
FIGHTERS_DIR = ROOT / "assets" / "fighters"

FONT_CANDIDATES = {
    "condensed": [
        "/usr/share/fonts/liberation-narrow/LiberationSansNarrow-Bold.ttf",
        "/usr/share/fonts/liberation-sans-fonts/LiberationSans-Bold.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    ],
    "italic": [
        "/usr/share/fonts/liberation-sans-fonts/LiberationSans-BoldItalic.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-BoldOblique.ttf",
    ],
    "bold": [
        "/usr/share/fonts/liberation-sans-fonts/LiberationSans-Bold.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    ],
}

LEFT_ACCENT = (16, 224, 152)     # Emerald neon
RIGHT_ACCENT = (255, 68, 102)    # Crimson-neon
GOLD = (255, 212, 71)
BG_DARK = (11, 14, 22)
WHITE = (245, 248, 255)
MUTED = (182, 192, 212)


def load_font(style: str, size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    for path in FONT_CANDIDATES.get(style, []):
        if os.path.exists(path):
            return ImageFont.truetype(path, size=size)
    return ImageFont.load_default()


SEASON_RECORDS_PATH = ROOT / "arena" / "season_records.json"


def load_stats(stats_path: Path = STATS_PATH) -> dict[str, dict[str, Any]]:
    data: dict[str, dict[str, Any]] = {}
    if stats_path.exists():
        with open(stats_path, "r", encoding="utf-8") as f:
            data.update(json.load(f))
    if SEASON_RECORDS_PATH.exists():
        with open(SEASON_RECORDS_PATH, "r", encoding="utf-8") as f:
            data.update(json.load(f))
    return data


def format_stats_line(model: str, stats: dict[str, dict[str, Any]]) -> tuple[str, str]:
    entry = stats.get(model)
    if not entry:
        return "DEBUT", "NEW CHALLENGER"
    if "series_wins" in entry:
        sw = int(entry.get("series_wins", 0))
        sl = int(entry.get("series_losses", 0))
        rw = int(entry.get("rounds_won", 0))
        rl = int(entry.get("rounds_lost", 0))
        matches = int(entry.get("matches", sw + sl))
        badge = str(entry.get("badge", "")).strip()
        if matches <= 0:
            return "DEBUT", badge or "NEW CHALLENGER"
        avg_score = int(entry.get("total_score", 0)) / matches
        top = f"{sw}W-{sl}L" + (f"  •  {badge}" if badge else "")
        bot = f"AVG {avg_score:.0f}  •  {rw}R-{rl}R"
        return top, bot
    played = entry.get("matches_played", 0)
    won = entry.get("matches_won", 0)
    total = entry.get("total_score", 0)
    high = entry.get("highest_score", 0)
    if played <= 0:
        return "DEBUT", "NEW CHALLENGER"
    win_rate = won / played * 100
    avg_score = total / played
    return f"{win_rate:.0f}% WIN  ({won}W-{played - won}L)", f"AVG {avg_score:.0f}  •  BEST {high}"


def pretty_name(model: str) -> str:
    formatted = re.sub(r"(\d)_(\d)", r"\1.\2", model)
    return formatted.replace("_", " ").upper()


def load_fighter_image(model: str, size: tuple[int, int]) -> Image.Image:
    for ext in (".png", ".jpg", ".jpeg", ".webp"):
        path = FIGHTERS_DIR / f"{model}{ext}"
        if path.exists():
            img = Image.open(path).convert("RGBA")
            return ImageOps.fit(img, size, method=Image.Resampling.LANCZOS)
    # Clean placeholder if no portrait exists yet
    placeholder = Image.new("RGBA", size, (24, 28, 40, 255))
    draw = ImageDraw.Draw(placeholder)
    font = load_font("condensed", max(28, size[0] // 8))
    label = pretty_name(model)[:10]
    bbox = draw.textbbox((0, 0), label, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    draw.text(((size[0] - tw) / 2, (size[1] - th) / 2), label, font=font, fill=MUTED)
    return placeholder


def draw_grid(img: Image.Image, step: int = 48, color: tuple[int, int, int, int] = (255, 255, 255, 14)) -> None:
    overlay = Image.new("RGBA", img.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    w, h = img.size
    for x in range(0, w, step):
        draw.line([(x, 0), (x, h)], fill=color, width=1)
    for y in range(0, h, step):
        draw.line([(0, y), (w, y)], fill=color, width=1)
    img.alpha_composite(overlay)


def draw_glow_line(
    base: Image.Image,
    p1: tuple[float, float],
    p2: tuple[float, float],
    color: tuple[int, int, int],
    core_width: int = 10,
) -> None:
    glow = Image.new("RGBA", base.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.line([p1, p2], fill=(*color, 180), width=core_width * 4)
    glow = glow.filter(ImageFilter.GaussianBlur(radius=18))
    base.alpha_composite(glow)
    core = ImageDraw.Draw(base)
    core.line([p1, p2], fill=(*WHITE, 255), width=core_width)


def draw_text_with_shadow(
    draw: ImageDraw.ImageDraw,
    pos: tuple[float, float],
    text: str,
    font: ImageFont.FreeTypeFont | ImageFont.ImageFont,
    fill: tuple[int, int, int],
    anchor: str = "mm",
    shadow_offset: int = 5,
    stroke_width: int = 0,
    stroke_fill: tuple[int, int, int] = (0, 0, 0),
) -> None:
    x, y = pos
    draw.text(
        (x + shadow_offset, y + shadow_offset),
        text,
        font=font,
        fill=(0, 0, 0, 220),
        anchor=anchor,
        stroke_width=stroke_width,
        stroke_fill=(0, 0, 0),
    )
    draw.text(
        (x, y),
        text,
        font=font,
        fill=fill,
        anchor=anchor,
        stroke_width=stroke_width,
        stroke_fill=stroke_fill,
    )


def render_card_16x9(
    left: str,
    right: str,
    title: str,
    subtitle: str,
    stats: dict[str, dict[str, Any]],
) -> Image.Image:
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))

    # Diagonal split halves
    left_img = load_fighter_image(left, (1080, 1080))
    right_img = load_fighter_image(right, (1080, 1080))

    left_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    left_layer.paste(left_img, (-40, 0))
    left_mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(left_mask).polygon([(0, 0), (w // 2 + 110, 0), (w // 2 - 110, h), (0, h)], fill=255)
    canvas.paste(left_layer, (0, 0), left_mask)

    right_layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    right_layer.paste(right_img, (w - 1040, 0))
    right_mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(right_mask).polygon([(w // 2 + 110, 0), (w, 0), (w, h), (w // 2 - 110, h)], fill=255)
    canvas.paste(right_layer, (0, 0), right_mask)

    # Dark tint for punchy contrast
    tint = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    td = ImageDraw.Draw(tint)
    td.polygon([(0, 0), (w // 2 + 110, 0), (w // 2 - 110, h), (0, h)], fill=(*LEFT_ACCENT, 26))
    td.polygon([(w // 2 + 110, 0), (w, 0), (w, h), (w // 2 - 110, h)], fill=(*RIGHT_ACCENT, 26))
    canvas.alpha_composite(tint)
    draw_grid(canvas, step=64, color=(255, 255, 255, 16))

    # Glowing diagonal slash divider
    draw_glow_line(canvas, (w // 2 + 110, 0), (w // 2 - 110, h), GOLD, core_width=10)

    # Solid header & footer bands drawn OVER the slash for razor-sharp typography
    bands = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bands)
    bd.rectangle([0, 0, w, 155], fill=(8, 10, 18, 225))
    bd.rectangle([0, h - 220, w, h], fill=(8, 10, 18, 235))
    canvas.alpha_composite(bands)

    # Accent bars along header & bottom banner
    draw = ImageDraw.Draw(canvas)
    draw.rectangle([0, h - 224, w // 2, h - 216], fill=(*LEFT_ACCENT, 255))
    draw.rectangle([w // 2, h - 224, w, h - 216], fill=(*RIGHT_ACCENT, 255))
    draw.rectangle([0, 152, w, 158], fill=(*GOLD, 255))

    # Header
    draw_text_with_shadow(draw, (w / 2, 62), title.upper(), load_font("condensed", 68), GOLD, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 120), subtitle.upper(), load_font("bold", 30), WHITE, shadow_offset=3)

    # Center VS badge
    badge_r = 112
    cx, cy = w // 2, h // 2 - 20
    badge_glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    ImageDraw.Draw(badge_glow).ellipse([cx - badge_r - 22, cy - badge_r - 22, cx + badge_r + 22, cy + badge_r + 22], fill=(*GOLD, 160))
    canvas.alpha_composite(badge_glow.filter(ImageFilter.GaussianBlur(radius=22)))
    draw = ImageDraw.Draw(canvas)
    draw.ellipse([cx - badge_r, cy - badge_r, cx + badge_r, cy + badge_r], fill=(14, 17, 26, 250), outline=GOLD, width=10)
    draw_text_with_shadow(draw, (cx - 4, cy - 2), "VS", load_font("italic", 122), GOLD, stroke_width=5)

    # Fighter names + stats
    l_line1, l_line2 = format_stats_line(left, stats)
    r_line1, r_line2 = format_stats_line(right, stats)

    draw_text_with_shadow(draw, (440, h - 160), pretty_name(left), load_font("condensed", 70), WHITE, stroke_width=3)
    draw_text_with_shadow(draw, (440, h - 98), l_line1, load_font("bold", 36), LEFT_ACCENT, shadow_offset=3)
    draw_text_with_shadow(draw, (440, h - 52), l_line2, load_font("bold", 26), MUTED, shadow_offset=2)

    draw_text_with_shadow(draw, (w - 440, h - 160), pretty_name(right), load_font("condensed", 70), WHITE, stroke_width=3)
    draw_text_with_shadow(draw, (w - 440, h - 98), r_line1, load_font("bold", 36), RIGHT_ACCENT, shadow_offset=3)
    draw_text_with_shadow(draw, (w - 440, h - 52), r_line2, load_font("bold", 26), MUTED, shadow_offset=2)

    return canvas.convert("RGB")


def render_card_9x16(
    left: str,
    right: str,
    title: str,
    subtitle: str,
    stats: dict[str, dict[str, Any]],
) -> Image.Image:
    w, h = 1080, 1920
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))

    top_img = load_fighter_image(left, (1080, 960))
    bot_img = load_fighter_image(right, (1080, 960))

    canvas.paste(top_img, (0, 110))
    canvas.paste(bot_img, (0, h // 2 - 30))

    tint = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    td = ImageDraw.Draw(tint)
    td.rectangle([0, 195, w, h // 2], fill=(*LEFT_ACCENT, 22))
    td.rectangle([0, h // 2, w, h], fill=(*RIGHT_ACCENT, 22))
    canvas.alpha_composite(tint)
    draw_grid(canvas, step=54, color=(255, 255, 255, 14))

    draw_glow_line(canvas, (0, h // 2 + 30), (w, h // 2 - 50), GOLD, core_width=10)

    bands = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bands)
    bd.rectangle([0, 0, w, 195], fill=(8, 10, 18, 240))
    bd.rectangle([0, 680, w, 835], fill=(8, 10, 18, 215))
    bd.rectangle([0, h - 240, w, h], fill=(8, 10, 18, 240))
    canvas.alpha_composite(bands)

    draw = ImageDraw.Draw(canvas)
    draw.rectangle([0, 192, w, 198], fill=(*GOLD, 255))
    draw.rectangle([0, 678, w, 682], fill=(*LEFT_ACCENT, 255))
    draw.rectangle([0, 833, w, 837], fill=(*LEFT_ACCENT, 255))
    draw.rectangle([0, h - 242, w, h - 236], fill=(*RIGHT_ACCENT, 255))
    draw_text_with_shadow(draw, (w / 2, 76), title.upper(), load_font("condensed", 68), GOLD, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 146), subtitle.upper(), load_font("bold", 28), WHITE, shadow_offset=3)

    # Top fighter banner (positioned cleanly above the center VS badge)
    l_line1, l_line2 = format_stats_line(left, stats)
    draw_text_with_shadow(draw, (w / 2, 732), pretty_name(left), load_font("condensed", 66), WHITE, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 796), f"{l_line1}  •  {l_line2}", load_font("bold", 26), LEFT_ACCENT, shadow_offset=2)

    # Center VS badge
    badge_r = 92
    cx, cy = w // 2, h // 2 - 10
    draw.ellipse([cx - badge_r, cy - badge_r, cx + badge_r, cy + badge_r], fill=(14, 17, 26, 250), outline=GOLD, width=9)
    draw_text_with_shadow(draw, (cx - 3, cy - 2), "VS", load_font("italic", 98), GOLD, stroke_width=4)

    # Bottom fighter banner
    r_line1, r_line2 = format_stats_line(right, stats)
    draw_text_with_shadow(draw, (w / 2, h - 165), pretty_name(right), load_font("condensed", 68), WHITE, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, h - 98), r_line1, load_font("bold", 34), RIGHT_ACCENT, shadow_offset=3)
    draw_text_with_shadow(draw, (w / 2, h - 52), r_line2, load_font("bold", 24), MUTED, shadow_offset=2)

    return canvas.convert("RGB")


def parse_results_csv(results_path: Path | None) -> list[dict[str, str]]:
    """Parse Robocode results.csv into ordered rows for the end scoreboard card."""
    if not results_path or not results_path.exists():
        return []
    rows: list[dict[str, str]] = []
    with open(results_path, "r", encoding="utf-8", errors="ignore") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("Results for") or line.startswith("Robot Name") or "COMPILATION_FAILED" in line:
                continue
            parts = [p.strip() for p in re.split(r"\t+", line) if p.strip()]
            if len(parts) < 2:
                continue
            name = re.sub(r"^(?:\d+(?:st|nd|rd|th):\s*)?(?:aibots\.)?", "", parts[0])
            name = re.sub(r"\s+\d+\.\d+\*?$", "", name).strip()
            rows.append({
                "rank": parts[0].split(":")[0].strip() if ":" in parts[0] else str(len(rows) + 1),
                "name": name,
                "score": parts[1] if len(parts) > 1 else "0",
                "survival": parts[2] if len(parts) > 2 else "0",
                "bullet_dmg": parts[4] if len(parts) > 4 else "0",
                "ram_dmg": parts[6] if len(parts) > 6 else "0",
                "wins": parts[8] if len(parts) > 8 else "0",
            })
    return rows


def is_interesting_match(
    results_rows: list[dict[str, str]],
    min_total_damage: int = 20,
    log_path: Path | None = None,
) -> bool:
    """Return False for dud/passive matches or matches where a bot was disabled/crashed."""
    if len(results_rows) < 2:
        return False
    if log_path and log_path.exists():
        log_text = log_path.read_text(encoding="utf-8", errors="ignore").lower()
        if any(flag in log_text for flag in ("has been disabled", "robot disabled", "stopped due to", "exception:")):
            return False
    total_dmg = 0
    for row in results_rows:
        for key in ("bullet_dmg", "ram_dmg"):
            nums = re.findall(r"\d+", str(row.get(key, "0")))
            if nums:
                total_dmg += int(nums[0])
    return total_dmg >= min_total_damage


def _wrap_text(text: str, max_chars: int = 38) -> list[str]:
    words = text.split()
    lines: list[str] = []
    cur = ""
    for w in words:
        cand = f"{cur} {w}".strip()
        if len(cand) <= max_chars:
            cur = cand
        else:
            if cur:
                lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines


def render_strategy_card_16x9(
    left: str,
    right: str,
    left_bullets: list[str],
    right_bullets: list[str],
    subtitle: str = "HOW THEY APPROACHED THE BATTLE",
) -> Image.Image:
    """Render a clean 1920x1080 side-by-side Game Plan / Strategy card."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw_grid(canvas, step=64, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 140], fill=(8, 10, 18, 255))
    draw.rectangle([0, 138, w, 144], fill=(*GOLD, 255))
    draw_text_with_shadow(draw, (w / 2, 70), "BOT STRATEGY BREAKDOWN", load_font("condensed", 68), GOLD, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 195), subtitle.upper(), load_font("bold", 26), MUTED, shadow_offset=2)

    panels = [
        (left, left_bullets, 70, LEFT_ACCENT),
        (right, right_bullets, w // 2 + 25, RIGHT_ACCENT),
    ]
    panel_w = w // 2 - 95
    panel_y, panel_h = 250, 740

    for name, bullets, px, accent in panels:
        draw.rounded_rectangle([px, panel_y, px + panel_w, panel_y + panel_h], radius=18, fill=(18, 22, 34, 245), outline=accent, width=4)
        port = load_fighter_image(name, (150, 150))
        canvas.paste(port, (px + 34, panel_y + 34))
        draw.rectangle([px + 32, panel_y + 32, px + 186, panel_y + 186], outline=accent, width=3)
        draw.text((px + 215, panel_y + 92), pretty_name(name), font=load_font("condensed", 48), fill=WHITE, anchor="lm")
        draw.text((px + 215, panel_y + 142), "AI GAME PLAN", font=load_font("bold", 24), fill=accent, anchor="lm")
        draw.line([(px + 34, panel_y + 214), (px + panel_w - 34, panel_y + 214)], fill=(*accent, 140), width=2)

        by = panel_y + 256
        b_font = load_font("bold", 30)
        for bullet in bullets[:4]:
            draw.ellipse([px + 42, by + 10, px + 56, by + 24], fill=accent)
            for line in _wrap_text(bullet.strip(), max_chars=36)[:3]:
                draw.text((px + 78, by), line, font=b_font, fill=WHITE, anchor="la")
                by += 40
            by += 26

    return canvas.convert("RGB")


def render_scoreboard_16x9(
    left: str,
    right: str,
    title: str,
    results_rows: list[dict[str, str]],
) -> Image.Image:
    """Render a centered, never-clipped 1920x1080 final scoreboard card."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw_grid(canvas, step=64, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    # Top banner
    draw.rectangle([0, 0, w, 140], fill=(8, 10, 18, 255))
    draw.rectangle([0, 138, w, 144], fill=(*GOLD, 255))
    draw_text_with_shadow(draw, (w / 2, 70), "FINAL SCOREBOARD", load_font("condensed", 72), GOLD, stroke_width=3)

    # Winner callout
    winner_name = pretty_name(results_rows[0]["name"]) if results_rows else pretty_name(left)
    winner_accent = LEFT_ACCENT
    if results_rows and right.lower().startswith(results_rows[0]["name"].lower()[:5]):
        winner_accent = RIGHT_ACCENT
    draw_text_with_shadow(draw, (w / 2, 215), f"WINNER: {winner_name}", load_font("condensed", 58), winner_accent, stroke_width=2)
    draw_text_with_shadow(draw, (w / 2, 268), title.upper(), load_font("bold", 26), MUTED, shadow_offset=2)

    # Side portraits
    l_port = load_fighter_image(left, (230, 230))
    r_port = load_fighter_image(right, (230, 230))
    canvas.paste(l_port, (65, 370))
    canvas.paste(r_port, (w - 295, 370))
    draw.rectangle([63, 368, 297, 602], outline=LEFT_ACCENT, width=4)
    draw.rectangle([w - 297, 368, w - 63, 602], outline=RIGHT_ACCENT, width=4)
    draw.text((180, 636), pretty_name(left), font=load_font("condensed", 28 if len(pretty_name(left)) > 14 else 34), fill=WHITE, anchor="mm")
    draw.text((w - 180, 636), pretty_name(right), font=load_font("condensed", 28 if len(pretty_name(right)) > 14 else 34), fill=WHITE, anchor="mm")

    # Clean centered table
    tx1, tx2 = 340, w - 340
    ty = 340
    draw.rounded_rectangle([tx1, ty, tx2, ty + 340], radius=16, fill=(18, 22, 34, 245), outline=GOLD, width=3)
    cols = [
        ("POS", tx1 + 70),
        ("BOT", tx1 + 290),
        ("TOTAL SCORE", tx1 + 590),
        ("SURVIVAL", tx1 + 800),
        ("BULLET DMG", tx1 + 980),
        ("RAM DMG", tx1 + 1140),
    ]
    header_font = load_font("bold", 22)
    row_font = load_font("bold", 28)
    draw.rectangle([tx1 + 3, ty + 3, tx2 - 3, ty + 68], fill=(28, 34, 52, 255))
    for label, cx in cols:
        draw.text((cx, ty + 36), label, font=header_font, fill=GOLD, anchor="mm")

    fallback_rows = [
        {"rank": "1st", "name": pretty_name(left), "score": "—", "survival": "—", "bullet_dmg": "—", "ram_dmg": "—"},
        {"rank": "2nd", "name": pretty_name(right), "score": "—", "survival": "—", "bullet_dmg": "—", "ram_dmg": "—"},
    ]
    display_rows = results_rows[:4] if results_rows else fallback_rows
    for idx, row in enumerate(display_rows):
        ry = ty + 125 + idx * 100
        if idx == 0:
            hl = Image.new("RGBA", (w, h), (0, 0, 0, 0))
            hd = ImageDraw.Draw(hl)
            hd.rounded_rectangle([tx1 + 16, ry - 36, tx2 - 16, ry + 36], radius=8, fill=(16, 185, 129, 48))
            hd.rectangle([tx1 + 16, ry - 36, tx1 + 24, ry + 36], fill=(*LEFT_ACCENT, 255))
            canvas.alpha_composite(hl)
            draw = ImageDraw.Draw(canvas)
        color = WHITE if idx == 0 else MUTED
        pos_color = GOLD if idx == 0 else MUTED
        values = [row["rank"], row["name"].upper()[:18], row["score"], row["survival"], row["bullet_dmg"], row["ram_dmg"]]
        for i, ((_, cx), val) in enumerate(zip(cols, values)):
            draw.text((cx, ry), str(val), font=row_font, fill=pos_color if i == 0 else color, anchor="mm")

    # Footer
    draw_text_with_shadow(draw, (w / 2, h - 90), "ROBOCODE AI ARENA  •  NEXT MATCH LOADING", load_font("bold", 28), MUTED, shadow_offset=2)
    return canvas.convert("RGB")


def render_scoreboard_9x16(
    left: str,
    right: str,
    title: str,
    results_rows: list[dict[str, str]],
) -> Image.Image:
    """Render a crisp, vertical 1080x1920 final scoreboard card for Shorts/X."""
    w, h = 1080, 1920
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw_grid(canvas, step=54, color=(255, 255, 255, 14))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 190], fill=(8, 10, 18, 255))
    draw.rectangle([0, 188, w, 194], fill=(*GOLD, 255))
    draw_text_with_shadow(draw, (w / 2, 76), "FINAL SCOREBOARD", load_font("condensed", 70), GOLD, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 144), title.upper(), load_font("bold", 26), MUTED, shadow_offset=2)

    winner_name = pretty_name(results_rows[0]["name"]) if results_rows else pretty_name(left)
    draw_text_with_shadow(draw, (w / 2, 290), f"WINNER: {winner_name}", load_font("condensed", 58), LEFT_ACCENT, stroke_width=2)

    # Side-by-side portraits
    l_port = load_fighter_image(left, (340, 340))
    r_port = load_fighter_image(right, (340, 340))
    canvas.paste(l_port, (130, 380))
    canvas.paste(r_port, (w - 470, 380))
    draw.rectangle([128, 378, 472, 722], outline=LEFT_ACCENT, width=5)
    draw.rectangle([w - 472, 378, w - 128, 722], outline=RIGHT_ACCENT, width=5)

    # Stacked clean scoreboard cards
    display_rows = results_rows[:2] if results_rows else [
        {"rank": "1st", "name": pretty_name(left), "score": "—", "survival": "—", "bullet_dmg": "—", "ram_dmg": "—"},
        {"rank": "2nd", "name": pretty_name(right), "score": "—", "survival": "—", "bullet_dmg": "—", "ram_dmg": "—"},
    ]
    for idx, row in enumerate(display_rows):
        cy = 830 + idx * 320
        outline = GOLD if idx == 0 else (90, 100, 125)
        draw.rounded_rectangle([70, cy, w - 70, cy + 260], radius=20, fill=(18, 22, 34, 245), outline=outline, width=4)
        draw.text((130, cy + 56), f"{row['rank']}  {row['name'].upper()[:16]}", font=load_font("condensed", 52), fill=GOLD if idx == 0 else WHITE, anchor="lm")
        draw.text((130, cy + 130), f"SCORE: {row['score']}", font=load_font("bold", 40), fill=LEFT_ACCENT if idx == 0 else RIGHT_ACCENT, anchor="lm")
        draw.text((130, cy + 198), f"SURV {row['survival']}  •  BULLET {row['bullet_dmg']}  •  RAM {row['ram_dmg']}", font=load_font("bold", 28), fill=MUTED, anchor="lm")

    draw_text_with_shadow(draw, (w / 2, h - 180), "FULL MATCH LINKED BELOW", load_font("condensed", 48), GOLD, stroke_width=2)
    draw_text_with_shadow(draw, (w / 2, h - 115), "ROBOCODE AI ARENA", load_font("bold", 28), MUTED, shadow_offset=2)
    return canvas.convert("RGB")


def render_info_card_16x9(
    headline: str,
    subtitle: str,
    bullets: list[str],
    footer: str = "github.com/toman92/robocode-ai",
    accent: tuple[int, int, int] = GOLD,
) -> Image.Image:
    """Render a crisp, high-contrast 1920x1080 Pilot intro or End CTA card."""
    w, h = 1920, 1080
    canvas = Image.new("RGBA", (w, h), (*BG_DARK, 255))
    draw_grid(canvas, step=64, color=(255, 255, 255, 16))
    draw = ImageDraw.Draw(canvas)

    draw.rectangle([0, 0, w, 150], fill=(8, 10, 18, 255))
    draw.rectangle([0, 148, w, 154], fill=(*accent, 255))
    draw_text_with_shadow(draw, (w / 2, 76), headline.upper(), load_font("condensed", 72), accent, stroke_width=3)
    draw_text_with_shadow(draw, (w / 2, 225), subtitle, load_font("bold", 34), WHITE, shadow_offset=2)

    box_x1, box_x2 = 220, w - 220
    box_y1, box_y2 = 290, 845
    draw.rounded_rectangle([box_x1, box_y1, box_x2, box_y2], radius=22, fill=(18, 22, 34, 245), outline=accent, width=4)

    by = box_y1 + 78
    b_font = load_font("bold", 40)
    for bullet in bullets[:4]:
        draw.ellipse([box_x1 + 72, by + 13, box_x1 + 92, by + 33], fill=LEFT_ACCENT)
        draw.text((box_x1 + 124, by), bullet, font=b_font, fill=WHITE, anchor="la")
        by += 112

    draw.rounded_rectangle([w // 2 - 420, h - 165, w // 2 + 420, h - 75], radius=16, fill=(18, 22, 34, 245), outline=LEFT_ACCENT, width=3)
    draw_text_with_shadow(draw, (w / 2, h - 120), footer, load_font("bold", 36), LEFT_ACCENT, shadow_offset=2)
    return canvas.convert("RGB")


def main() -> None:
    parser = argparse.ArgumentParser(description="Render fighting-game VS cards for Robocode AI.")
    parser.add_argument("--left", required=True, help="Left/top model key (e.g. YiCoder_9b)")
    parser.add_argument("--right", required=True, help="Right/bottom model key (e.g. DeepseekCoder_6_7b)")
    parser.add_argument("--title", default="ROBOCODE AI ARENA", help="Top banner title")
    parser.add_argument("--subtitle", default="BEST OF 5  •  AI CODING SHOWDOWN", help="Subtitle under title")
    parser.add_argument("--out-dir", default=str(ROOT / "video" / "out"), help="Output directory")
    parser.add_argument("--stats", default=str(STATS_PATH), help="Path to global_stats.json")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    stats = load_stats(Path(args.stats))

    wide = render_card_16x9(args.left, args.right, args.title, args.subtitle, stats)
    wide_path = out_dir / f"{args.left}_vs_{args.right}_16x9.png"
    wide.save(wide_path)

    tall = render_card_9x16(args.left, args.right, args.title, args.subtitle, stats)
    tall_path = out_dir / f"{args.left}_vs_{args.right}_9x16.png"
    tall.save(tall_path)

    print(f"Saved 16:9 card: {wide_path}")
    print(f"Saved 9:16 card: {tall_path}")


if __name__ == "__main__":
    main()
