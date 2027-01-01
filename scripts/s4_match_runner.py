#!/usr/bin/env python3
"""Season 4 evolving match runner: 5 recorded rounds (3 compile retries) -> 100-round headless decider.

Usage:
  set -a && source .env && set +a
  uv run --with requests --with PyYAML python3 scripts/s4_match_runner.py \
    --ep 1 --left Qwen37Plus --right Ling31Flash --out-dir /path/to/s4_ep1
"""
from __future__ import annotations

import argparse
import json
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

import requests

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "orchestrator"))
import main as orch  # reuse clean_code() & assemble_code()

DRAW_PATH = REPO / "arena" / "s4_draw.json"
IMAGE = "robocode-ai-robocode-engine:latest"
MAX_COMPILE_ATTEMPTS = 3
NUM_EVOLVE_ROUNDS = 5
DECIDER_ROUNDS = 100
RECORD_TPS = 20


def openrouter_call(
    model_id: str,
    prompt: str,
    price_in: float,
    price_out: float,
    max_tokens: int = 16384,
) -> tuple[str, dict]:
    api_key = os.environ["OPENROUTER_API_KEY"]
    payload = {
        "model": model_id,
        "messages": [{"role": "user", "content": prompt}],
        "temperature": 0.2,
        "max_tokens": max_tokens,
        "reasoning": {"enabled": False},
    }
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    r = requests.post("https://openrouter.ai/api/v1/chat/completions", headers=headers, json=payload, timeout=180)
    if r.status_code == 400:
        # Reasoning-mandatory models reject enabled=false; minimal keeps output fast & crisp
        payload["reasoning"] = {"effort": "minimal"}
        r = requests.post("https://openrouter.ai/api/v1/chat/completions", headers=headers, json=payload, timeout=180)
    r.raise_for_status()
    data = r.json()
    raw = data["choices"][0]["message"].get("content") or ""
    if not raw.strip():
        # Some reasoning-mandatory models silently return empty content instead of 400
        payload["reasoning"] = {"effort": "minimal"}
        payload["max_tokens"] = max(max_tokens, 16384)
        r = requests.post("https://openrouter.ai/api/v1/chat/completions", headers=headers, json=payload, timeout=180)
        r.raise_for_status()
        data = r.json()
        raw = data["choices"][0]["message"].get("content") or ""
    if not raw.strip():
        # Final fallback: force minimal reasoning with conciseness nudge so reasoning-heavy models return code
        payload["reasoning"] = {"effort": "minimal"}
        payload["max_tokens"] = 32768
        payload["messages"] = [
            {
                "role": "user",
                "content": prompt + "\n\nKeep your answer concise and under 400 lines of Java. Do not overthink — output the complete Java code block immediately.",
            }
        ]
        r = requests.post("https://openrouter.ai/api/v1/chat/completions", headers=headers, json=payload, timeout=240)
        r.raise_for_status()
        data = r.json()
        raw = data["choices"][0]["message"].get("content") or ""
    if not raw.strip():
        raise RuntimeError(f"Empty content from {model_id} (finish_reason={data['choices'][0].get('finish_reason')})")

    usage = data.get("usage", {})
    pt = int(usage.get("prompt_tokens", 0) or 0)
    ct = int(usage.get("completion_tokens", 0) or 0)
    tt = int(usage.get("total_tokens", pt + ct) or (pt + ct))
    rt = int((usage.get("completion_tokens_details") or {}).get("reasoning_tokens", 0) or 0)
    cost = usage.get("cost")
    if cost is None:
        cost = (pt * price_in + ct * price_out) / 1_000_000.0
    else:
        cost = float(cost)
    return raw, {
        "prompt_tokens": pt,
        "completion_tokens": ct,
        "reasoning_tokens": rt,
        "total_tokens": tt,
        "cost_usd": round(cost, 6),
    }


def compile_check(arena_dir: Path, bot_name: str, java_code: str) -> tuple[bool, str]:
    bot_path = arena_dir / "robots" / "aibots" / f"{bot_name}.java"
    bot_path.parent.mkdir(parents=True, exist_ok=True)
    bot_path.write_text(java_code, encoding="utf-8")
    proc = subprocess.run(
        [
            "docker", "run", "--rm",
            "-v", f"{arena_dir}:/arena",
            "--entrypoint", "javac",
            IMAGE,
            "-cp", "/opt/robocode/libs/robocode.jar:/arena/robots",
            "-d", "/arena/robots",
            f"/arena/robots/aibots/{bot_name}.java",
        ],
        capture_output=True,
        text=True,
    )
    ok = proc.returncode == 0
    if ok:
        props = arena_dir / "robots" / "aibots" / f"{bot_name}.properties"
        props.write_text(
            f"robot.java.source.included=true\nrobot.version=1.0\nrobot.author.name=AI\n"
            f"robot.classname=aibots.{bot_name}\nrobot.name={bot_name}\n",
            encoding="utf-8",
        )
    return ok, (proc.stdout + proc.stderr).strip()


def build_prompt(
    bot_name: str,
    opponent_name: str,
    round_num: int,
    history: list[dict],
    prev_code: str | None,
    compile_error: str | None,
    dud_warning: str | None = None,
) -> str:
    header = (
        f"You are writing a competitive 1v1 Java Robocode AdvancedRobot named `{bot_name}` in `package aibots;` "
        f"fighting `{opponent_name}` in Season 4 of Robocode AI Arena.\n"
        "Format: 5 evolving rounds (recorded live), followed by a 100-round headless decider of the final Round-5 bots!\n\n"
        "CRITICAL JAVA / ROBOCODE RULES:\n"
        "- Class declaration MUST be: `public class " + bot_name + " extends AdvancedRobot`\n"
        "- Use only standard `robocode.*` and `java.awt.*` / `java.util.*` classes.\n"
        "- Do NOT reference `BulletHitRobotEvent` (it does not exist in Robocode — valid events are "
        "`ScannedRobotEvent`, `HitByBulletEvent`, `HitRobotEvent`, `HitWallEvent`, `BulletHitEvent`, `BulletMissedEvent`, `RobotDeathEvent`, `WinEvent`).\n"
        "- Any helper methods called from static contexts must be `static`.\n"
        "- Stay active every turn: sweep/lock radar reliably (`setTurnRadarRightRadians`), turn gun toward target, fire bullets regularly, and avoid hugging walls.\n"
        "- Output ONLY complete compilable Java code inside a single ```java fenced block.\n\n"
    )
    if compile_error:
        return (
            header
            + f"Your Round {round_num} code FAILED to compile with javac:\n```\n{compile_error}\n```\n\n"
            + f"Previous attempt:\n```java\n{prev_code or ''}\n```\n\n"
            + "Fix ALL compiler errors while keeping your combat strategy intact. Return complete compilable Java."
        )
    if round_num == 1 or not prev_code:
        warn_block = f"\nIMPORTANT FIX FROM PREVIOUS DUD ATTEMPT:\n{dud_warning}\n" if dud_warning else ""
        return (
            header
            + warn_block
            + "This is Round 1 of 5. Write a strong, active, competitive 1v1 duel bot "
            "(reliable radar lock, smart movement/dodging, wall avoidance, predictive aiming, smart firepower management)."
        )
    hist_lines = []
    for h in history:
        me = h["scores"][bot_name]
        op = h["scores"][opponent_name]
        winner = "WIN" if me["won"] else "LOSS"
        dud_tag = " [LOW ENGAGEMENT]" if me["bdmg"] == 0 else ""
        hist_lines.append(
            f"- Round {h['round']}: {winner}{dud_tag} | You: {me['total']} pts (surv {me['surv']}, bullet dmg {me['bdmg']}, ram {me['rdmg']}) "
            f"vs {opponent_name}: {op['total']} pts (surv {op['surv']}, bullet dmg {op['bdmg']}, ram {op['rdmg']})"
        )
    wins = sum(1 for h in history if h["scores"][bot_name]["won"])
    losses = len(history) - wins
    warn_block = f"\nENGAGEMENT WARNING:\n{dud_warning}\n" if dud_warning else ""
    return (
        header
        + f"This is Round {round_num} of 5. Your cumulative record so far is {wins}W–{losses}L:\n"
        + "\n".join(hist_lines)
        + warn_block
        + f"\n\nYour previous Round {round_num - 1} code:\n```java\n{prev_code}\n```\n\n"
        + "Analyze what worked and what failed in Rounds 1–"
        + str(round_num - 1)
        + ". Make targeted, concrete improvements to win both this round AND the 100-round decider after Round 5. "
        + "Preserve everything that already works. Return complete compilable Java."
    )


def detect_dud_warnings(arena_dir: Path, left: str, right: str, scores: dict[str, dict]) -> dict[str, str]:
    """Flag bots that failed to engage (0 bullet damage, disabled, or exception in battle.log)."""
    warnings: dict[str, str] = {}
    battle_log = ""
    log_path = arena_dir / "battle.log"
    if log_path.exists():
        battle_log = log_path.read_text(encoding="utf-8", errors="ignore").lower()
    for bot in (left, right):
        reasons = []
        if scores[bot]["bdmg"] == 0:
            reasons.append("landed 0 bullet damage (verify radar lock, gun turn alignment, and firing)")
        if f"{bot.lower()}" in battle_log and ("disabled" in battle_log or "exception" in battle_log):
            reasons.append("showed disabled/exception in battle.log (guard against null/div-by-zero and blocking calls)")
        if reasons:
            warnings[bot] = "In the previous round you " + " and ".join(reasons) + ". Actively move, lock radar, aim, and fire every round!"
    return warnings


def parse_results_csv(csv_path: Path) -> dict[str, dict]:
    lines = csv_path.read_text(encoding="utf-8").strip().splitlines()
    out: dict[str, dict] = {}
    for line in lines[2:]:
        parts = line.split("\t")
        name = parts[0].split()[1].replace("aibots.", "")
        score_parts = parts[1].split()
        out[name] = {
            "total": int(score_parts[0]),
            "pct": score_parts[1].strip("()") if len(score_parts) > 1 else "0%",
            "surv": int(parts[2].strip()),
            "surv_bonus": int(parts[3].strip()),
            "bdmg": int(parts[4].strip()),
            "bdmg_bonus": int(parts[5].strip()),
            "rdmg": int(parts[6].strip()),
            "ram_bonus": int(parts[7].strip()),
            "won": int(parts[8].strip()),
            "seconds": int(parts[9].strip()),
        }
    return out


def write_battle_file(arena_dir: Path, left: str, right: str, num_rounds: int, inactivity: int = 450) -> None:
    battle = (
        f"robocode.battleField.width=800\n"
        f"robocode.battleField.height=600\n"
        f"robocode.battle.numRounds={num_rounds}\n"
        f"robocode.battle.gunCoolingRate=0.1\n"
        f"robocode.battle.rules.inactivityTime={inactivity}\n"
        f"robocode.battle.hideEnemyNames=false\n"
        f"robocode.battle.selectedRobots=aibots.{left}*,aibots.{right}*\n"
    )
    (arena_dir / "match.battle").write_text(battle, encoding="utf-8")


def run_recorded_round(arena_dir: Path, left: str, right: str, round_num: int) -> dict[str, dict]:
    write_battle_file(arena_dir, left, right, num_rounds=1)
    (arena_dir / "tps.config").write_text(f"{RECORD_TPS}\n", encoding="utf-8")
    video_name = f"round_{round_num}.mp4"
    (arena_dir / "video_output.path").write_text(f"/arena/{video_name}\n", encoding="utf-8")
    results_file = arena_dir / "results.csv"
    if results_file.exists():
        results_file.unlink()

    name = f"rbc-s4-rec-{os.getpid()}-r{round_num}"
    subprocess.run(
        [
            "docker", "run", "-d", "--rm", "--name", name,
            "-e", "RECORD_VIDEO=true",
            "-e", "RECORD_RES=1920x1080",
            "-e", "RECORD_FPS=30",
            "-e", "SPEED_RUN=false",
            "-v", f"{arena_dir}:/arena",
            IMAGE,
        ],
        check=True,
        stdout=subprocess.DEVNULL,
    )
    try:
        (arena_dir / "start_battle.flag").write_text("go\n", encoding="utf-8")
        # Functional polling: wait for Robocode engine to write results.csv (0.1s per GEMINI.md)
        deadline = time.time() + 180
        while time.time() < deadline:
            if results_file.exists() and results_file.stat().st_size > 40:
                break
            time.sleep(0.1)
        if not results_file.exists() or results_file.stat().st_size <= 40:
            raise TimeoutError(f"Recorded round {round_num} timed out waiting for results.csv")
        # Functional wait: allow ffmpeg inside container to finish flushing mp4 moov atom
        time.sleep(1.5)
        round_csv = arena_dir / f"round_{round_num}_results.csv"
        shutil.copy2(results_file, round_csv)
        return parse_results_csv(round_csv)
    finally:
        subprocess.run(["docker", "stop", "-t", "5", name], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def run_headless_decider(arena_dir: Path, left: str, right: str, num_rounds: int = DECIDER_ROUNDS) -> dict:
    write_battle_file(arena_dir, left, right, num_rounds=num_rounds)
    out_csv = arena_dir / "rounds_100.csv"
    if out_csv.exists():
        out_csv.unlink()
    proc = subprocess.run(
        [
            "docker", "run", "--rm",
            "-v", f"{arena_dir}:/arena",
            "-w", "/opt/robocode",
            "--entrypoint", "bash",
            IMAGE,
            "-lc",
            "rm -rf /opt/robocode/robots && ln -s /arena/robots /opt/robocode/robots && "
            "./robocode.sh -battle /arena/match.battle -nodisplay -results /arena/rounds_100.csv",
        ],
        capture_output=True,
        text=True,
        timeout=300,
    )
    if proc.returncode != 0 or not out_csv.exists():
        raise RuntimeError(f"100-round decider failed (rc={proc.returncode}):\n{proc.stdout[-800:]}\n{proc.stderr[-800:]}")
    parsed = parse_results_csv(out_csv)
    ranked = sorted(parsed.items(), key=lambda kv: -kv[1]["total"])
    return {
        "num_rounds": num_rounds,
        "winner": ranked[0][0],
        "loser": ranked[1][0],
        "results": parsed,
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--ep", type=int, required=True)
    ap.add_argument("--left", required=True)
    ap.add_argument("--right", required=True)
    ap.add_argument("--out-dir", type=Path, required=True)
    ap.add_argument("--draw", type=Path, default=DRAW_PATH, help="Bracket draw JSON (default: arena/s4_draw.json)")
    ap.add_argument("--season", type=int, default=4)
    ap.add_argument("--resume", action="store_true", help="Resume from saved evolution_log.json / token_usage.json")
    args = ap.parse_args()

    draw = json.loads(args.draw.read_text(encoding="utf-8"))
    models = draw["models"]
    arena = args.out_dir.resolve()
    arena.mkdir(parents=True, exist_ok=True)
    (arena / "robots" / "aibots").mkdir(parents=True, exist_ok=True)

    left, right = args.left, args.right
    history: list[dict] = []
    last_good_code: dict[str, str] = {}
    token_usage: dict[str, dict] = {
        b: {
            "model": models[b]["slug"],
            "price_in_per_m": models[b]["in"],
            "price_out_per_m": models[b]["out"],
            "prompt_tokens": 0,
            "completion_tokens": 0,
            "reasoning_tokens": 0,
            "total_tokens": 0,
            "cost_usd": 0.0,
            "rounds": [],
        }
        for b in (left, right)
    }
    evo_log: list[dict] = []
    dud_warnings: dict[str, str] = {}
    start_round = 1
    if args.resume and (arena / "evolution_log.json").exists():
        evo_log = json.loads((arena / "evolution_log.json").read_text(encoding="utf-8"))
        if (arena / "token_usage.json").exists():
            token_usage = json.loads((arena / "token_usage.json").read_text(encoding="utf-8"))
        for entry in evo_log:
            history.append({"round": entry["round"], "scores": entry["scores"]})
            for b in (left, right):
                java_p = arena / f"round_{entry['round']}" / f"{b}.java"
                if java_p.exists():
                    last_good_code[b] = java_p.read_text(encoding="utf-8")
        start_round = len(evo_log) + 1
        print(f"Resuming S4 Ep {args.ep} from Round {start_round} ({len(evo_log)} round(s) loaded)", flush=True)

    for r in range(start_round, NUM_EVOLVE_ROUNDS + 1):
        print(f"\n=== S{args.season} EP {args.ep} — ROUND {r}/{NUM_EVOLVE_ROUNDS} ===", flush=True)
        r_dir = arena / f"round_{r}"
        r_dir.mkdir(parents=True, exist_ok=True)
        round_meta = {"round": r, "bots": {}}

        for bot, opp in ((left, right), (right, left)):
            m_info = models[bot]
            compile_err: str | None = None
            prev_attempt: str | None = last_good_code.get(bot)
            compiled = False
            attempts = 0
            bot_round_cost = 0.0
            bot_round_tok = 0

            for attempt in range(1, MAX_COMPILE_ATTEMPTS + 1):
                attempts = attempt
                prompt = build_prompt(bot, opp, r, history, prev_attempt, compile_err, dud_warning=dud_warnings.get(bot))
                try:
                    raw, u = openrouter_call(m_info["slug"], prompt, m_info["in"], m_info["out"])
                except RuntimeError as e:
                    print(f"  ⚠️ {bot} R{r} generation error attempt {attempt}/{MAX_COMPILE_ATTEMPTS}: {e}", flush=True)
                    continue
                cleaned = orch.clean_code(raw)
                assembled = orch.assemble_code(bot, cleaned)
                prev_attempt = assembled

                tu = token_usage[bot]
                tu["prompt_tokens"] += u["prompt_tokens"]
                tu["completion_tokens"] += u["completion_tokens"]
                tu["reasoning_tokens"] += u["reasoning_tokens"]
                tu["total_tokens"] += u["total_tokens"]
                tu["cost_usd"] = round(tu["cost_usd"] + u["cost_usd"], 6)
                bot_round_cost += u["cost_usd"]
                bot_round_tok += u["total_tokens"]

                ok, err = compile_check(arena, bot, assembled)
                if ok:
                    compiled = True
                    last_good_code[bot] = assembled
                    (r_dir / f"{bot}.java").write_text(assembled, encoding="utf-8")
                    print(f"  ✅ {bot} R{r} compiled (attempt {attempt}/{MAX_COMPILE_ATTEMPTS}, {bot_round_tok} tok, ${bot_round_cost:.5f})", flush=True)
                    break
                compile_err = err
                print(f"  ⚠️ {bot} R{r} compile failed attempt {attempt}/{MAX_COMPILE_ATTEMPTS}", flush=True)

            rolled_back = False
            if not compiled:
                if bot in last_good_code:
                    rolled_back = True
                    compile_check(arena, bot, last_good_code[bot])
                    (r_dir / f"{bot}.java").write_text(last_good_code[bot], encoding="utf-8")
                    print(f"  ↩️ {bot} R{r} rolled back to last compiling round", flush=True)
                else:
                    raise RuntimeError(f"{bot} failed to compile in Round 1 after {MAX_COMPILE_ATTEMPTS} attempts:\n{compile_err}")

            token_usage[bot]["rounds"].append({"round": r, "attempts": attempts, "tokens": bot_round_tok, "cost_usd": round(bot_round_cost, 6), "rolled_back": rolled_back})
            round_meta["bots"][bot] = {"attempts": attempts, "compiled": compiled, "rolled_back": rolled_back, "tokens": bot_round_tok, "cost_usd": round(bot_round_cost, 6)}

        scores = run_recorded_round(arena, left, right, r)
        dud_warnings = detect_dud_warnings(arena, left, right, scores)
        for db, dw in dud_warnings.items():
            print(f"  [DUD] {db}: {dw}", flush=True)
        entry = {"round": r, "scores": scores}
        history.append(entry)
        round_meta["scores"] = scores
        if dud_warnings:
            round_meta["dud_warnings"] = dud_warnings
        evo_log.append(round_meta)
        (arena / "evolution_log.json").write_text(json.dumps(evo_log, indent=2) + "\n", encoding="utf-8")
        (arena / "token_usage.json").write_text(json.dumps(token_usage, indent=2) + "\n", encoding="utf-8")
        print(f"  📊 R{r} result: {left}={scores[left]['total']} ({scores[left]['won']}W) vs {right}={scores[right]['total']} ({scores[right]['won']}W)", flush=True)

    print(f"\n=== S{args.season} EP {args.ep} — {DECIDER_ROUNDS}-ROUND HEADLESS DECIDER ===", flush=True)
    decider = run_headless_decider(arena, left, right, DECIDER_ROUNDS)
    evolve_wins = {b: sum(1 for h in history if h["scores"][b]["won"]) for b in (left, right)}
    decider["evolve_5_round_wins"] = evolve_wins
    decider["comeback"] = (evolve_wins[decider["winner"]] < evolve_wins[decider["loser"]])
    (arena / "decider_100.json").write_text(json.dumps(decider, indent=2) + "\n", encoding="utf-8")
    w, l = decider["winner"], decider["loser"]
    rw, rl = decider["results"][w], decider["results"][l]
    print(f"🏆 DECIDER WINNER: {w} ({rw['won']}W–{rl['won']}W | {rw['total']}–{rl['total']} pts) | 5R was {evolve_wins} | comeback={decider['comeback']}", flush=True)


if __name__ == "__main__":
    main()
