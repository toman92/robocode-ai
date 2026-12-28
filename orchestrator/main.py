import time
import os
import requests
import re
import json
import signal
import sys
import datetime
import logging
import shutil
import threading
import random
from openai import OpenAI
from rich.console import Console
from rich.text import Text
from rich.table import Table
import yaml

OLLAMA_URL = os.environ.get("OLLAMA_BASE_URL", "http://local_ollama:11434")
TTS_URL = os.environ.get("TTS_BASE_URL", "http://local_kokoro_tts:8880/v1")
GLOBAL_STATS_PATH = "/arena/global_stats.json"
GLOBAL_LEADERBOARD_PATH = "/arena/global_leaderboard.md"

console = Console()

def load_global_stats():
    if os.path.exists(GLOBAL_STATS_PATH):
        try:
            with open(GLOBAL_STATS_PATH, "r") as f:
                return json.load(f)
        except Exception:
            pass
    return {}

def save_global_stats(stats):
    with open(GLOBAL_STATS_PATH, "w") as f:
        json.dump(stats, f, indent=4)

def update_global_leaderboard(competition_history):
    stats = load_global_stats()
    
    for match in competition_history:
        results = match.get("results", {})
        ticks = match.get("ticks", 0)
        
        bot_names = list(results.keys())
        if len(bot_names) != 2: continue
        
        bot_a, bot_b = bot_names[0], bot_names[1]
        score_a, score_b = results[bot_a], results[bot_b]
        
        for bot in bot_names:
            if bot not in stats:
                stats[bot] = {"matches_played": 0, "matches_won": 0, "total_score": 0, "highest_score": 0, "lowest_score": 999999, "total_ticks": 0}
        
        # Update A
        stats[bot_a]["matches_played"] += 1
        stats[bot_a]["total_ticks"] += ticks
        if score_a != -1:
            stats[bot_a]["total_score"] += score_a
            if score_a > stats[bot_a]["highest_score"]: stats[bot_a]["highest_score"] = score_a
            if score_a < stats[bot_a]["lowest_score"]: stats[bot_a]["lowest_score"] = score_a
        if score_a > score_b: stats[bot_a]["matches_won"] += 1
            
        # Update B
        stats[bot_b]["matches_played"] += 1
        stats[bot_b]["total_ticks"] += ticks
        if score_b != -1:
            stats[bot_b]["total_score"] += score_b
            if score_b > stats[bot_b]["highest_score"]: stats[bot_b]["highest_score"] = score_b
            if score_b < stats[bot_b]["lowest_score"]: stats[bot_b]["lowest_score"] = score_b
        if score_b > score_a: stats[bot_b]["matches_won"] += 1

    save_global_stats(stats)
    
    def sort_key(item):
        data = item[1]
        played = data.get("matches_played", 0)
        wins = data.get("matches_won", 0)
        win_rate = (wins / played * 100) if played > 0 else 0
        avg_score = (data.get("total_score", 0) / played) if played > 0 else 0
        return (win_rate, avg_score)
        
    sorted_stats = sorted(stats.items(), key=sort_key, reverse=True)
    
    lines = [
        "# Global Robocode AI Leaderboard",
        "",
        "> [!INFO]",
        "> Rankings are determined by **Win Rate %**, tie-broken by **Average Score**.",
        "",
        "| Rank | Model | Win Rate | Avg Score | Matches Played | Matches Won | Highest Score | Lowest Score | Avg Ticks/Match |",
        "|------|-------|----------|-----------|----------------|-------------|---------------|--------------|-----------------|"
    ]
    for i, (bot, data) in enumerate(sorted_stats, 1):
        played = data.get("matches_played", 0)
        wins = data.get("matches_won", 0)
        win_rate = (wins / played * 100) if played > 0 else 0
        avg_score = (data.get("total_score", 0) / played) if played > 0 else 0
        avg_ticks = (data.get("total_ticks", 0) // played) if played > 0 else 0
        high = data.get("highest_score", 0)
        low = data.get("lowest_score", 0) if data.get("lowest_score", 999999) != 999999 else 0
        
        lines.append(f"| {i} | {bot} | {win_rate:.1f}% | {avg_score:.1f} | {played} | {wins} | {high} | {low} | {avg_ticks} |")
        
    with open(GLOBAL_LEADERBOARD_PATH, "w") as f:
        f.write("\n".join(lines) + "\n")
    logging.info("Global leaderboard updated.")

def extract_ticks_from_telemetry(telemetry_path):
    max_turn = 0
    if not os.path.exists(telemetry_path):
        return 0
    with open(telemetry_path, "r") as f:
        telemetry_regex = re.compile(r"\[TELEMETRY\]\s*(\{.*\})")
        for line in f:
            match = telemetry_regex.search(line)
            if match:
                try:
                    data = json.loads(match.group(1))
                    turn = int(data.get("turn", 0))
                    if turn > max_turn:
                        max_turn = turn
                except:
                    pass
    return max_turn

def load_config():
    if os.path.exists("config.yaml"):
        try:
            with open("config.yaml", "r") as f: return yaml.safe_load(f)
        except Exception: pass
    return {"max_matches": 3, "tps": 100}

VRAM_WARNING_THRESHOLD_GB = 7.0

def check_vram_footprint(config_path, active_models):
    # config.yaml already annotates each model with its approximate size as a
    # "# X GB" comment; PyYAML discards comments, so re-scan the raw text for
    # them instead of hardcoding a model->size table that would go stale.
    if not active_models or not os.path.exists(config_path):
        return None

    sizes = {}
    pattern = re.compile(r'^\s*#?\s*([A-Za-z0-9_]+)\s*:\s*"[^"]+"\s*#\s*([\d.]+)\s*GB', re.IGNORECASE)
    with open(config_path, "r") as f:
        for line in f:
            m = pattern.match(line)
            if m:
                sizes[m.group(1)] = float(m.group(2))

    known = {name: sizes[name] for name in active_models if name in sizes}
    if len(known) < len(active_models):
        return None  # a model is missing a size annotation; don't guess

    total = sum(known.values())
    if total <= VRAM_WARNING_THRESHOLD_GB:
        return None

    breakdown = ", ".join(f"{name} (~{gb:.1f}GB)" for name, gb in known.items())
    return (
        f"Selected models total ~{total:.1f}GB ({breakdown}), likely exceeding available VRAM. "
        f"Expect a full model reload on every generation turn -- consider a smaller pairing."
    )

def clean_code(raw_text: str) -> str:
    # Reasoning models (DeepSeek-R1, Qwen3, ...) emit a <think>...</think> block
    # before the real answer, sometimes with decoy code fences inside it. Strip
    # closed blocks entirely; an unclosed one means generation was cut off
    # mid-thought, so drop it (and anything after) since there's no real answer.
    cleaned_text = re.sub(r'<think>.*?</think>', '', raw_text, flags=re.DOTALL | re.IGNORECASE)
    cleaned_text = re.sub(r'<think>.*$', '', cleaned_text, flags=re.DOTALL | re.IGNORECASE)
    cleaned_text = re.sub(r'<[^>]*[｜▁][^>]*>', '', cleaned_text)

    blocks = re.findall(r'```(?:java)?\s*(.*?)```', cleaned_text, re.DOTALL | re.IGNORECASE)
    if blocks:
        code = max(blocks, key=len).strip()
    else:
        start_match = re.search(r'(package\s+|import\s+|public\s+class\s+)', cleaned_text, re.IGNORECASE)
        if start_match:
            code = cleaned_text[start_match.start():].strip()
        else:
            # Skip any conversational preamble ("Sure, here's the strategy:") by
            # jumping to the first line that actually looks like code.
            code_line = re.search(r'^.*[;{}]\s*$', cleaned_text, re.MULTILINE)
            code = cleaned_text[code_line.start():].strip() if code_line else cleaned_text.strip()

    code = code.replace('```', "")
    last_brace_idx = code.rfind('}')
    if last_brace_idx != -1: code = code[:last_brace_idx + 1]
    
    open_braces = code.count('{')
    close_braces = code.count('}')
    if open_braces > close_braces: code += "\n" + "}\n" * (open_braces - close_braces)
    return code.strip()

def assemble_code(robot_name, llm_code):
    code = re.sub(r'public\s+class\s+[a-zA-Z0-9_]+', f'public class {robot_name}', llm_code)
    code = re.sub(r'package\s+[a-zA-Z0-9_\.]+\s*;', '', code, flags=re.IGNORECASE)
    return "package aibots;\n\n" + code.strip()

NUM_PREDICT_DEFAULT = 2048
NUM_PREDICT_RETRY = 4096
# Generous enough for template + API cheat sheet + full previous-match code +
# compile errors (prompt grows every match); well below what local 7-9B coder
# models actually support, so this just stops Ollama from silently truncating
# context instead of erroring.
NUM_CTX = 8192
# Survive a multi-minute battle round without Ollama idle-evicting the model
# (default keep_alive is 5m), which would force an avoidable full reload.
KEEP_ALIVE = "30m"

def parse_model_spec(model_spec: str) -> tuple[str, str]:
    """Parse '<provider>/<model>' into (provider, model_id), defaulting to ollama."""
    for prefix in ("openrouter/", "gemini/", "openai/", "ollama/"):
        if model_spec.startswith(prefix):
            return prefix[:-1], model_spec[len(prefix):]
    return "ollama", model_spec


def generate_robot(model: str, robot_name: str, prompt: str, match_num, reason: str) -> tuple:
    console.print(f"[bold cyan][Match {match_num}][/bold cyan] [bold yellow]{robot_name}[/bold yellow] ({model}): {reason}")
    provider, model_id = parse_model_spec(model)

    try:
        if provider == "ollama":
            # think=False avoids wasting the num_predict budget on a reasoning preamble
            # for hybrid-reasoning models (DeepSeek-R1, Qwen3, ...); non-reasoning
            # models ignore the field.
            payload = {
                "model": model_id, "prompt": prompt, "stream": False, "think": False,
                "keep_alive": KEEP_ALIVE,
                "options": {"temperature": 0.2, "num_predict": NUM_PREDICT_DEFAULT, "num_ctx": NUM_CTX},
            }
            response = requests.post(f"{OLLAMA_URL}/api/generate", json=payload)
            response.raise_for_status()
            data = response.json()

            if data.get("done_reason") == "length" and payload["options"]["num_predict"] < NUM_PREDICT_RETRY:
                console.print(f"  [yellow]{robot_name}: generation was truncated (hit num_predict limit), retrying with a larger budget.[/yellow]")
                payload["options"]["num_predict"] = NUM_PREDICT_RETRY
                response = requests.post(f"{OLLAMA_URL}/api/generate", json=payload)
                response.raise_for_status()
                data = response.json()

            raw_response = data.get("response", "")
        elif provider == "gemini":
            api_key = os.environ["GEMINI_API_KEY"]
            url = f"https://generativelanguage.googleapis.com/v1beta/models/{model_id}:generateContent"
            payload = {
                "contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {"temperature": 0.2, "maxOutputTokens": NUM_PREDICT_RETRY},
            }
            response = requests.post(url, headers={"x-goog-api-key": api_key}, json=payload, timeout=120)
            response.raise_for_status()
            raw_response = response.json()["candidates"][0]["content"]["parts"][0]["text"]
        elif provider in ("openrouter", "openai"):
            if provider == "openrouter":
                client = OpenAI(base_url="https://openrouter.ai/api/v1", api_key=os.environ["OPENROUTER_API_KEY"])
            else:
                client = OpenAI(api_key=os.environ["OPENAI_API_KEY"])
            resp = client.chat.completions.create(
                model=model_id,
                temperature=0.2,
                max_tokens=NUM_PREDICT_RETRY,
                messages=[{"role": "user", "content": prompt}],
            )
            raw_response = resp.choices[0].message.content or ""
        else:
            return f"// API Error: Unsupported provider '{provider}'", "", ""

        llm_code = clean_code(raw_response)

        if len(llm_code) < 10: return "GENERATION_FAILED: The model returned no code logic.", "", raw_response
        return assemble_code(robot_name, llm_code), llm_code, raw_response
    except Exception as e:
        return f"// API Error: {e}", "", ""

def create_match_file(robot_a: str, robot_b: str, num_rounds: int):
    with open("/arena/match.battle", "w") as f:
        f.write(f"robocode.battleField.width=800\nrobocode.battleField.height=600\nrobocode.battle.numRounds={num_rounds}\nrobocode.battle.gunCoolingRate=0.1\nrobocode.battle.rules.inactivityTime=450\nrobocode.battle.hideEnemyNames=true\nrobocode.battle.selectedRobots=aibots.{robot_a}*,aibots.{robot_b}*\n")

def parse_results_for_bot(bot_name: str) -> int:
    if not os.path.exists("/arena/results.csv"): return 0
    try:
        with open("/arena/results.csv", "r") as f:
            content = f.read()
            if "COMPILATION_FAILED" in content: return -1
            for line in content.splitlines():
                if bot_name in line:
                    parts = re.split(r'\t|,', line)
                    found = False
                    for p in parts:
                        if bot_name in p: found = True; continue
                        if found:
                            scores = re.findall(r'\d+', p)
                            if scores: return int(scores[0])
    except: pass
    return 0

def check_compilation_status(bot_name: str, bot_code: str):
    if bot_code.startswith("GENERATION_FAILED"): return False, bot_code
    log_path = f"/arena/{bot_name}_compile.log"
    if not os.path.exists(log_path): return True, ""
    with open(log_path, "r") as f:
        errors = [l for l in f.read().splitlines() if l.strip() and not l.startswith("Picked up")]
    return (False, "\n".join(errors)) if errors else (True, "")

def execute_single_match(session_dir, models, bot_history, match_num, num_rounds, config, template_content, prompt_template, api_cheat_sheet_content, match_id_prefix=""):
    match_dir = os.path.join(session_dir, f"{match_id_prefix}match_{match_num}".replace(" ", "_"))
    os.makedirs(match_dir, exist_ok=True)
    console.print(f"\n[bold blue]─── {match_id_prefix}Match {match_num} ───[/bold blue]")
    
    bot_dir = "/arena/robots/aibots/"
    if os.path.exists(bot_dir):
        for f in os.listdir(bot_dir):
            if f == "TelemetryRobot.java" or f == "TelemetryRobot.class":
                continue
            keep_file = False
            for bot_name in models.keys():
                if f.startswith(bot_name + ".") or f.startswith(bot_name + "$"):
                    keep_file = True
                    break
            if not keep_file:
                try:
                    path_to_remove = os.path.join(bot_dir, f)
                    if os.path.isdir(path_to_remove):
                        import shutil
                        shutil.rmtree(path_to_remove)
                    else:
                        os.remove(path_to_remove)
                except Exception:
                    pass
    
    for bot_name, model_tag in models.items():
        if bot_history[bot_name]["disqualified"] or bot_history[bot_name].get("permanently_disqualified", False) or not bot_history[bot_name]["needs_generation"]: continue

        current_bot_template = template_content.replace("[NAME]", bot_name)
        prompt_to_send = prompt_template.replace("{bot_name}", bot_name).replace("{current_bot_template}", current_bot_template).replace("{api_cheat_sheet}", api_cheat_sheet_content)
        
        ok, errors = check_compilation_status(bot_name, bot_history[bot_name]["last_code"])
        if not ok:
            prompt_to_send += f"\n\nCRITICAL ERROR: FAILED TO COMPILE. Errors:\n{errors}\n\nLast working code to use as base:\n```java\n{bot_history[bot_name]['last_working_code'] or current_bot_template}\n```"
            reason = "Fixing compilation errors."
        elif match_num > 1 and bot_history[bot_name]["last_score"] != -1:
            prompt_to_send += f"\n\nFEEDBACK: Scored {bot_history[bot_name]['last_score']} points. Previous code:\n```java\n{bot_history[bot_name]['last_code']}\n```\nImprove it."
            reason = f"Optimizing strategy (Score: {bot_history[bot_name]['last_score']})."
        else:
            reason = "Initial strategy generation."
            
        assembled, _, raw = generate_robot(model_tag, bot_name, prompt_to_send, match_num, reason)
        bot_history[bot_name]["last_code"] = assembled
        
        with open(os.path.join(match_dir, f"{bot_name}_prompt.txt"), "w") as f: f.write(prompt_to_send)
        with open(os.path.join(match_dir, f"{bot_name}_raw_response.txt"), "w") as f: f.write(raw)
        with open(os.path.join(match_dir, f"{bot_name}.java"), "w") as f: f.write(assembled)
        with open(f"/arena/robots/aibots/{bot_name}.java", "w") as f: f.write(assembled)

    if os.path.exists("/arena/results.csv"): os.remove("/arena/results.csv")
    bot_names = list(models.keys())
    create_match_file(bot_names[0], bot_names[1], num_rounds)
    for bot in bot_names:
        if os.path.exists(f"/arena/{bot}_compile.log"): os.remove(f"/arena/{bot}_compile.log")
        
    tps = config.get("tps", 100)
    with open("/arena/tps.config", "w") as f: f.write(str(tps))
    open("/arena/start_battle.flag", "w").close()
    
    while not os.path.exists("/arena/results.csv"):
        if os.path.exists("/arena/stop.flag"): return None
        time.sleep(0.1)
    time.sleep(0.5)

    results_raw = ""
    for _ in range(3):
        if os.path.exists("/arena/results.csv"):
            with open("/arena/results.csv", "r") as f: results_raw = f.read()
            if results_raw.strip(): break
        time.sleep(0.2)
        
    battle_occurred = "COMPILATION_FAILED" not in results_raw and results_raw.strip() != ""
    current_results = {}
    match_aborted = False

    for bot_name in bot_names:
        if bot_history[bot_name].get("permanently_disqualified", False):
            current_results[bot_name] = -1
            continue
            
        ok, errors = check_compilation_status(bot_name, bot_history[bot_name]["last_code"])
        if not ok:
            bot_history[bot_name]["compile_attempts"] += 1
            if errors:
                with open(os.path.join(match_dir, f"{bot_name}_compile_error.log"), "w") as f: f.write(errors)
            if bot_history[bot_name]["compile_attempts"] >= 2:
                if bot_history[bot_name]["has_compiled_once"]:
                    code = bot_history[bot_name]["last_working_code"]
                    with open(f"/arena/robots/aibots/{bot_name}.java", "w") as f: f.write(code)
                    bot_history[bot_name]["last_code"] = code
                    bot_history[bot_name]["needs_generation"] = False
                    bot_history[bot_name]["compile_attempts"] = 0
                    match_aborted = True
                else:
                    bot_history[bot_name]["disqualified"] = True
                    current_results[bot_name] = -1
                    console.print(f"  [bold red]🚨 {bot_name} DISQUALIFIED 🚨[/bold red]")
            else:
                bot_history[bot_name]["needs_generation"] = True
                match_aborted = True
                console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold red]COMPILE FAILED ({bot_history[bot_name]['compile_attempts']}/2)[/bold red]")
        else:
            if battle_occurred:
                score = parse_results_for_bot(bot_name)
                current_results[bot_name] = score
                bot_history[bot_name]["last_score"] = score
                bot_history[bot_name]["last_working_code"] = bot_history[bot_name]["last_code"]
                bot_history[bot_name]["has_compiled_once"] = True
                console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold green]Score: {score}[/bold green]")
            else:
                bot_history[bot_name]["needs_generation"] = False
                bot_history[bot_name]["last_working_code"] = bot_history[bot_name]["last_code"]
                bot_history[bot_name]["has_compiled_once"] = True

    if not battle_occurred and not match_aborted:
        for bot in bot_names:
            if bot_history[bot]["disqualified"] or bot_history[bot].get("permanently_disqualified", False): current_results[bot] = -1
            else:
                current_results[bot] = 150
                bot_history[bot]["last_score"] = 150
        battle_occurred = True

    ticks = 0
    if battle_occurred and not match_aborted:
        aggregated_telemetry = []
        if os.path.exists("/arena/robots/aibots"):
            for bot in bot_names:
                data_log = f"/arena/robots/aibots/{bot}.data/telemetry.log"
                if os.path.exists(data_log):
                    with open(data_log, "r") as f: aggregated_telemetry.extend(f.readlines())
                    open(data_log, "w").close()
        telemetry_path = os.path.join(match_dir, "telemetry.log")
        with open(telemetry_path, "w") as f:
            if os.path.exists("/arena/battle.log"):
                with open("/arena/battle.log", "r") as engine_log: f.write(engine_log.read())
                f.write("\n--- ROBOT TELEMETRY ---\n")
            f.writelines(aggregated_telemetry)
        
        ticks = extract_ticks_from_telemetry(telemetry_path)
        for bot in bot_names:
            bot_history[bot]["needs_generation"] = True
            bot_history[bot]["compile_attempts"] = 0
            
            if current_results.get(bot) == -1 and not bot_history[bot]["has_compiled_once"]:
                bot_history[bot]["total_matches_disqualified"] = bot_history[bot].get("total_matches_disqualified", 0) + 1
                
            if bot_history[bot].get("total_matches_disqualified", 0) >= 2:
                bot_history[bot]["permanently_disqualified"] = True
                bot_history[bot]["disqualified"] = True
                console.print(f"  [bold red]🚨 {bot} PERMANENTLY DISQUALIFIED (Failed to compile in 2 matches) 🚨[/bold red]")
            else:
                bot_history[bot]["disqualified"] = False

    return {
        "match_num": match_num,
        "match_dir": match_dir,
        "results": current_results,
        "ticks": ticks,
        "aborted": match_aborted
    }

def generate_commentary(match_dir, match_num, commentary_model, max_matches, match_history):
    try:
        telemetry_path = os.path.join(match_dir, "telemetry.log")
        if not os.path.exists(telemetry_path):
            console.print(f"  [yellow]No telemetry log found for match {match_num}, skipping.[/yellow]")
            return

        # Parse telemetry with Regex for robustness
        events = []
        telemetry_regex = re.compile(r"\[TELEMETRY\]\s*(\{.*\})")
        with open(telemetry_path, "r") as f:
            for line in f:
                match = telemetry_regex.search(line)
                if match:
                    try:
                        event_data = json.loads(match.group(1))
                        events.append(event_data)
                    except Exception as e:
                        logging.error(f"Match {match_num} Commentary: Failed to parse telemetry line. Error: {e}")
                        pass

        if not events:
            console.print(f"  [yellow]No valid telemetry events found in log. Skipping.[/yellow]")
            return

        # Calculate Running Standings
        cumulative_scores = {}
        for m in match_history:
            if m["match_num"] <= match_num:
                for bot, score in m["results"].items():
                    cumulative_scores[bot] = cumulative_scores.get(bot, 0) + score

        standings_str = ", ".join([f"{bot} ({score} pts)" for bot, score in cumulative_scores.items()])
        is_final = "THIS IS THE FINAL DECIDER MATCH!" if match_num == max_matches else ""
        context_string = f"Match {match_num} of {max_matches}. {is_final} Current Standings: {standings_str}."

        # Summarize timeline and calculate stats
        stats = {}
        timeline = []
        events.sort(key=lambda x: int(x.get("turn", 0)))

        for e in events:
            bot = e.get("bot", "Unknown")
            if bot not in stats:
                stats[bot] = {"hits_landed": 0, "hits_received": 0, "rams": 0, "wall_crashes": 0, "wins": 0}

            evt = e.get("event")
            if evt == "bullet_hit":
                stats[bot]["hits_landed"] += 1
            elif evt == "hit_by_bullet":
                stats[bot]["hits_received"] += 1
            elif evt == "hit_robot":
                stats[bot]["rams"] += 1
            elif evt == "hit_wall":
                stats[bot]["wall_crashes"] += 1
            elif evt == "win":
                stats[bot]["wins"] += 1

        max_events = 60
        sampled_events = events
        if len(events) > max_events:
            sampled_events = events[:15] + events[::len(events)//(max_events-40)][:15] + events[-30:]

        for e in sampled_events:
            turn = e.get("turn", "?")
            bot = e.get("bot", "Unknown")
            evt = e.get("event", "action")
            if evt == "round_start":
                timeline.append(f"T{turn}: {bot} enters.")
            elif evt == "scanned":
                timeline.append(f"T{turn}: {bot} spotted enemy.")
            elif evt == "hit_by_bullet":
                timeline.append(f"T{turn}: {bot} hit by bullet.")
            elif evt == "bullet_hit":
                timeline.append(f"T{turn}: {bot} landed a clean hit.")
            elif evt == "robot_death":
                timeline.append(f"T{turn}: {bot} destroyed an enemy.")
            elif evt == "death":
                timeline.append(f"T{turn}: {bot} was destroyed.")
            elif evt == "win":
                timeline.append(f"T{turn}: {bot} is the champion.")
            elif evt == "hit_robot":
                timeline.append(f"T{turn}: {bot} rammed an enemy.")
            elif evt == "hit_wall":
                timeline.append(f"T{turn}: {bot} crashed into wall.")

        match_logs = " ".join(timeline)
        stats_summary = json.dumps(stats)

        # 1. Generate Script
        llm_client = OpenAI(base_url=f"{OLLAMA_URL}/v1", api_key="not-needed")

        system_prompt = (
            "You are a legendary, high-energy esports shoutcaster for 'Robocode AI Arena'. "
            "This is a strict 1v1 duel between two robots. Never imply there are more than two participants. "
            "Your commentary must be thrilling, descriptive, and based ON THE ACTUAL DATA provided. "
            "Acknowledge the tournament context (e.g., 'Welcome to match 2 of 5') and use the standings provided to add drama. "
            "DO NOT USE ALL-CAPS. Use correct punctuation, exclamation marks, and commas for natural speech flow. "
            "Provide a comprehensive play-by-play summary (6-10 sentences). "
            "Incorporate specific stats like 'landed 15 clean hits' or 'crashed into the wall 3 times' if they appear in the data. "
            "Avoid robotic repetitive phrases. Make it sound like a live broadcast! "
            "Output ONLY the spoken script. No stage directions, no 'Commentator:', no markdown."
        )

        script_response = llm_client.chat.completions.create(
            model=commentary_model,
            messages=[
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": f"CONTEXT: {context_string}. MATCH DATA: stats={stats_summary}, timeline={match_logs}"}
            ],
            extra_body={
                "options": {
                    "num_ctx": 4096
                }
            }
        )
        commentary_script = script_response.choices[0].message.content.strip()
        # Clean up any residual markers
        commentary_script = re.sub(r'^(Commentator:|Here is|Sure|The match|Match \d+:)\s*', '', commentary_script, flags=re.IGNORECASE)
        commentary_script = commentary_script.replace("**", "").replace("#", "").replace("`", "")

        script_path = os.path.join(match_dir, "commentary_script.txt")
        with open(script_path, "w") as f:
            f.write(commentary_script)

        console.print(f"  [italic green]\"{commentary_script}\"[/italic green]")

        # 2. Generate Audio
        tts_client = OpenAI(base_url=TTS_URL, api_key="not-needed")

        # Switched voice to am_adam for energetic male commentary
        with tts_client.audio.speech.with_streaming_response.create(
            model="kokoro",
            voice="am_adam",
            input=commentary_script,
            response_format="mp3"
        ) as response:
            output_path = os.path.join(match_dir, "commentary.mp3")
            response.stream_to_file(output_path)

        console.print(f"  [dim]Audio generated -> {output_path}[/dim]")

    except Exception as e:
        console.print(f"  [bold red]Error generating commentary: {e}[/bold red]")

def trigger_commentary(history, config, template_path, models_dict):
    completed_match_dirs = [(m.get("match_num", 0), m.get("match_dir", "")) for m in history if m.get("match_dir")]
    if completed_match_dirs:
        if "advanced" in template_path.lower():
            commentary_model = config.get("commentary_model", "llama3.1:8b")
            try:
                for bot_model in set(models_dict.values()):
                    requests.post(f"{OLLAMA_URL}/api/generate", json={"model": bot_model, "keep_alive": 0}, timeout=5)
                time.sleep(2)
            except:
                pass
            console.print("\n[bold yellow]🎬 Generating Match Commentary Sequentially 🎬[/bold yellow]")
            for m_num, m_dir in completed_match_dirs:
                console.print(f"[bold cyan]Match {m_num}:[/bold cyan] Generating script & audio...")
                generate_commentary(m_dir, m_num, commentary_model, len(history), history)
        else:
            console.print("\n[dim]Basic template detected. Skipping sequential commentary generation.[/dim]")

def generate_competition_report(history, config, session_dir, template_path, final_standings=None):
    lines = [
        f"# Competition Report",
        f"**Template Used:** `{template_path}`",
        f"**Date:** {datetime.datetime.now().strftime('%Y-%m-%d %H:%M:%S')}",
        ""
    ]
    
    if final_standings:
        lines.append("## Standings")
        for idx, bot in enumerate(final_standings):
            place = ["1st", "2nd", "3rd", "4th"][idx] if idx < 4 else f"{idx+1}th"
            lines.append(f"{idx+1}. **{bot}** ({place})")
        lines.append("")
        
    lines.append("## Match History")
    for m in history:
        res = m.get('results', {})
        res_str = " vs ".join([f"{b} ({s})" for b,s in res.items()])
        lines.append(f"- **{m.get('round_name', 'Match')} {m.get('match_num')}**: {res_str} | Ticks: {m.get('ticks')}")
        
    with open(os.path.join(session_dir, "competition_report.md"), "w") as f:
        f.write("\n".join(lines) + "\n")
    console.print(f"\n[bold green]Report saved to {session_dir}/competition_report.md[/bold green]")

def run_competition(config, session_dir, template_content, prompt_template, api_cheat_sheet_content, template_path):
    comp_models = config.get("competition_models", {})
    if len(comp_models) not in [4, 8, 16]:
        console.print(f"[bold red]Competition mode requires 4, 8, or 16 models (found {len(comp_models)}).[/bold red]")
        return
        
    bracket = list(comp_models.items())
    random.shuffle(bracket) 
    
    matches_per_pairing = config.get("matches_per_pairing", 3)
    num_rounds = config.get("num_rounds", 10)
    
    if len(bracket) == 16:
        round_names = ["Round of 16", "Quarter-finals", "Semi-finals", "Final"]
    elif len(bracket) == 8:
        round_names = ["Quarter-finals", "Semi-finals", "Final"]
    else:
        round_names = ["Semi-finals", "Final"]
        
    current_round = 0
    competition_history = [] 
    final_standings = []
    third_place_match_competitors = []
    
    while len(bracket) > 1:
        r_name = round_names[current_round]
        console.print(f"\n[bold magenta]=== {r_name} ===[/bold magenta]")
        next_bracket = []
        losers_bracket = []
        
        for i in range(0, len(bracket), 2):
            bot_a, tag_a = bracket[i]
            bot_b, tag_b = bracket[i+1]
            console.print(f"\n[bold cyan]Pairing: {bot_a} vs {bot_b}[/bold cyan]")
            
            pairing_score_a, pairing_score_b = 0, 0
            pairing_models = {bot_a: tag_a, bot_b: tag_b}
            bot_hist = {
                bot_a: {"last_code": "", "last_working_code": "", "has_compiled_once": False, "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False},
                bot_b: {"last_code": "", "last_working_code": "", "has_compiled_once": False, "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False}
            }
            
            m = 1
            while m <= matches_per_pairing:
                prefix = f"{r_name} - "
                res = execute_single_match(session_dir, pairing_models, bot_hist, m, num_rounds, config, template_content, prompt_template, api_cheat_sheet_content, match_id_prefix=prefix)
                if res is None: return
                if res["aborted"]: continue
                
                res["round_name"] = r_name
                competition_history.append(res)
                
                sa = res["results"].get(bot_a, 0)
                sb = res["results"].get(bot_b, 0)
                if sa != -1: pairing_score_a += sa
                if sb != -1: pairing_score_b += sb
                m += 1
                
            if pairing_score_a >= pairing_score_b:
                next_bracket.append((bot_a, tag_a))
                losers_bracket.append((bot_b, tag_b))
                console.print(f"[bold green]>> {bot_a} advances! ({pairing_score_a} vs {pairing_score_b})[/bold green]")
            else:
                next_bracket.append((bot_b, tag_b))
                losers_bracket.append((bot_a, tag_a))
                console.print(f"[bold green]>> {bot_b} advances! ({pairing_score_b} vs {pairing_score_a})[/bold green]")
                
        if r_name == "Semi-finals":
            third_place_match_competitors = losers_bracket
            
        bracket = next_bracket
        current_round += 1

    winner = bracket[0][0]
    runner_up = losers_bracket[0][0]
    final_standings = [winner, runner_up]
    console.print(f"\n[bold yellow]🏆 COMPETITION WINNER: {winner} 🏆[/bold yellow]\n")
    
    if len(third_place_match_competitors) == 2:
        console.print(f"\n[bold magenta]=== Third-Place Playoff ===[/bold magenta]")
        bot_a, tag_a = third_place_match_competitors[0]
        bot_b, tag_b = third_place_match_competitors[1]
        pairing_score_a, pairing_score_b = 0, 0
        pairing_models = {bot_a: tag_a, bot_b: tag_b}
        bot_hist = {
            bot_a: {"last_code": "", "last_working_code": "", "has_compiled_once": False, "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False},
            bot_b: {"last_code": "", "last_working_code": "", "has_compiled_once": False, "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False}
        }
        
        m = 1
        while m <= matches_per_pairing:
            prefix = "Third-Place Playoff - "
            res = execute_single_match(session_dir, pairing_models, bot_hist, m, num_rounds, config, template_content, prompt_template, api_cheat_sheet_content, match_id_prefix=prefix)
            if res is None: return
            if res["aborted"]: continue
            
            res["round_name"] = "Third-Place Playoff"
            competition_history.append(res)
            
            sa = res["results"].get(bot_a, 0)
            sb = res["results"].get(bot_b, 0)
            if sa != -1: pairing_score_a += sa
            if sb != -1: pairing_score_b += sb
            m += 1
            
        if pairing_score_a >= pairing_score_b:
            final_standings.extend([bot_a, bot_b])
            console.print(f"[bold green]>> {bot_a} takes 3rd Place! ({pairing_score_a} vs {pairing_score_b})[/bold green]")
        else:
            final_standings.extend([bot_b, bot_a])
            console.print(f"[bold green]>> {bot_b} takes 3rd Place! ({pairing_score_b} vs {pairing_score_a})[/bold green]")
    
    generate_competition_report(competition_history, config, session_dir, template_path, final_standings=final_standings)
    update_global_leaderboard(competition_history)

def main():
    while True:
        config = load_config()
        speed_run = os.environ.get("SPEED_RUN", "false").lower() == "true"
        session_dir = f"/arena/logs/{datetime.datetime.now().strftime('%Y%m%d_%H%M%S')}_session"
        os.makedirs(session_dir, exist_ok=True)
        
        logging.basicConfig(filename=os.path.join(session_dir, "orchestrator.log"), level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s", force=True)
        
        template_path = config.get("template_path", "orchestrator/templates/v11_api_robot_template.java")
        prompt_path = config.get("prompt_path", "orchestrator/prompts/v11_prompt.txt")
        
        with open(template_path, "r") as f: template_content = f.read()
        with open(prompt_path, "r") as f: prompt_template = f.read()
        
        api_cheat_sheet_content = ""
        cheat_path = "orchestrator/prompts/robocode_api_advanced.txt" if "TelemetryRobot" in template_content or "AdvancedRobot" in template_content else "orchestrator/prompts/robocode_api_robot.txt"
        if os.path.exists(cheat_path):
            with open(cheat_path, "r") as f: api_cheat_sheet_content = f.read()

        os.makedirs("/arena/robots/aibots", exist_ok=True)
        if os.path.exists("orchestrator/templates/TelemetryRobot.java"):
            shutil.copy("orchestrator/templates/TelemetryRobot.java", "/arena/robots/aibots/TelemetryRobot.java")

        for f in ["/arena/start_battle.flag", "/arena/results.csv"]:
            if os.path.exists(f): os.remove(f)

        is_comp = config.get("competition_mode", False)
        
        if is_comp:
            console.print("[bold green]🏆 Robocode AI Competition Started 🏆[/bold green]")
            run_competition(config, session_dir, template_content, prompt_template, api_cheat_sheet_content, template_path)
        else:
            models = config.get("models", {})
            if len(models) != 2:
                console.print("[bold red]Standard mode requires exactly 2 models.[/bold red]")
                break
            vram_warning = check_vram_footprint("config.yaml", list(models.keys()))
            if vram_warning:
                console.print(f"[bold yellow]⚠️  {vram_warning}[/bold yellow]")
            console.print("[bold green]🤖 Robocode AI 1v1 Tournament Started 🤖[/bold green]")
            
            bot_hist = {n: {"last_code": "", "last_working_code": "", "has_compiled_once": False, "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False} for n in models}
            match_history = []
            m = 1
            max_matches = config.get("max_matches", 3)
            num_rounds = config.get("num_rounds", 5)
            
            while m <= max_matches:
                res = execute_single_match(session_dir, models, bot_hist, m, num_rounds, config, template_content, prompt_template, api_cheat_sheet_content)
                if res is None: break
                if res["aborted"]: continue
                res["round_name"] = "Match"
                match_history.append(res)
                m += 1
            
            generate_competition_report(match_history, config, session_dir, template_path)
            update_global_leaderboard(match_history)
            trigger_commentary(match_history, config, template_path, models)
            
        bot_dir = "/arena/robots/aibots/"
        if os.path.exists(bot_dir):
            for f in os.listdir(bot_dir):
                if f.endswith(".java") and f != "TelemetryRobot.java":
                    try: os.remove(os.path.join(bot_dir, f))
                    except: pass
                    
        print("\nAction: [R]estart Tournament, [E]xit? ", end="", flush=True)
        try: choice = sys.stdin.readline().strip().lower()
        except: break
        if choice != 'r': break

if __name__ == "__main__":
    main()
