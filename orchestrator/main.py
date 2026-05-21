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
from openai import OpenAI
from rich.console import Console
from rich.text import Text
from rich.table import Table

import yaml

OLLAMA_URL = os.environ.get("OLLAMA_BASE_URL", "http://local_ollama:11434")
TTS_URL = os.environ.get("TTS_BASE_URL", "http://local_kokoro_tts:8880/v1")

console = Console()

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

def load_config():
    config_path = "config.yaml"
    if os.path.exists(config_path):
        try:
            with open(config_path, "r") as f:
                return yaml.safe_load(f)
        except Exception as e:
            console.print(f"[bold red]Error loading config.yaml: {e}[/bold red]")
    return {"max_matches": 10, "tps": 100}

def clean_code(raw_text: str) -> str:
    """
    Strips conversational filler and extracts Java code.
    """
    # 1. Handle models that might use special characters/delimiters
    cleaned_text = re.sub(r'<[^>]*[｜▁][^>]*>', '', raw_text)
    
    # 2. Try to extract from markdown backticks
    backticks = "\x60\x60\x60" 
    pattern = backticks + r'(?:java)?\s*(.*?)' + backticks
    match = re.search(pattern, cleaned_text, re.DOTALL | re.IGNORECASE)
    
    if match:
        code = match.group(1).strip()
    else:
        # 3. Fallback: Find the first Java keyword and strip everything before it
        start_match = re.search(r'(package\s+|import\s+|public\s+class\s+)', cleaned_text, re.IGNORECASE)
        if start_match:
            code = cleaned_text[start_match.start():].strip()
        else:
            code = cleaned_text.strip()
    
    # Basic cleanup: Remove residual backticks if any
    code = code.replace(backticks, "")
    
    # Ensure correct brace balance at the very end
    last_brace_idx = code.rfind('}')
    if last_brace_idx != -1:
        code = code[:last_brace_idx + 1]
        
    open_braces = code.count('{')
    close_braces = code.count('}')
    if open_braces > close_braces:
        code += "\n" + "}\n" * (open_braces - close_braces)
            
    return code.strip()

def assemble_code(robot_name, llm_code, template_content):
    """
    Final guardrail: Ensures the class name and package are correct.
    We expect the LLM to have provided the FULL class.
    """
    # Force the class name to match the robot_name
    code = re.sub(r'public\s+class\s+[a-zA-Z0-9_]+', f'public class {robot_name}', llm_code)
    
    # Remove any existing package declaration and force our own
    code = re.sub(r'package\s+[a-zA-Z0-9_\.]+\s*;', '', code, flags=re.IGNORECASE)
    code = "package aibots;\n\n" + code.strip()
    
    return code

def generate_robot(model: str, robot_name: str, prompt: str, match_num: int, reason: str, template_content: str) -> tuple[str, str, str]:
    console.print(f"[bold cyan][Match {match_num}][/bold cyan] [bold yellow]{robot_name}[/bold yellow] ({model}): {reason}")
    
    payload = {
        "model": model,
        "prompt": prompt,
        "stream": False,
        "options": {
            "temperature": 0.2, #0.2 originally
            "num_predict": 2048
        }
    }
    
    start_time = time.time()
    try:
        response = requests.post(f"{OLLAMA_URL}/api/generate", json=payload)
        response.raise_for_status()
        duration = time.time() - start_time
        
        raw_response = response.json().get("response", "")
        llm_code = clean_code(raw_response)
        
        # Guardrail: Detect empty or extremely short responses
        if len(llm_code) < 10:
            console.print(f"  [bold red]Generation Failed: {robot_name} returned 0 or too few characters.[/bold red]")
            return "GENERATION_FAILED: The model returned no code logic.", "", raw_response

        # Guardrail: Check for basic Robocode commands
        essential_commands = ['ahead', 'back', 'turn', 'fire', 'scan', 'set', 'get']
        has_logic = any(cmd in llm_code.lower() for cmd in essential_commands)
        if not has_logic:
            console.print(f"  [bold orange3]Warning: {robot_name} logic seems empty.[/bold orange3]")
        
        console.print(f"  [dim]Generation took {duration:.1f}s ({len(llm_code)} chars)[/dim]")
        return assemble_code(robot_name, llm_code, template_content), llm_code, raw_response
        
    except Exception as e:
        console.print(f"[bold red]API Error for {robot_name}: {e}[/bold red]")
        return f"// API Communication Error: {e}", "", ""

def create_match_file(robot_a: str, robot_b: str, num_rounds: int = 3):
    battle_config = f"""robocode.battleField.width=800
robocode.battleField.height=600
robocode.battle.numRounds={num_rounds}
robocode.battle.gunCoolingRate=0.1
robocode.battle.rules.inactivityTime=450
robocode.battle.hideEnemyNames=true
robocode.battle.selectedRobots=aibots.{robot_a}*,aibots.{robot_b}*
"""
    with open("/arena/match.battle", "w") as f:
        f.write(battle_config)

def parse_results_for_bot(bot_name: str) -> int:
    if not os.path.exists("/arena/results.csv"):
        return 0
    try:
        with open("/arena/results.csv", "r") as f:
            content = f.read()
            if "COMPILATION_FAILED" in content:
                return -1
            
            lines = content.splitlines()
            for line in lines:
                if bot_name in line:
                    # Robocode CSV columns are typically: 1st (Rank), 2nd (Total Score), ...
                    # Example: 1st	aibots.DeepSeekBot*	1450	...
                    # We split by tabs/whitespace and look for the first number AFTER the bot name
                    parts = re.split(r'\t|,', line)
                    found_bot = False
                    for part in parts:
                        if bot_name in part:
                            found_bot = True
                            continue
                        if found_bot:
                            # The first number we find after the bot name is the Total Score
                            scores = re.findall(r'\d+', part)
                            if scores:
                                return int(scores[0])
    except Exception as e:
        console.print(f"[dim red]Error parsing score for {bot_name}: {e}[/dim red]")
    return 0

def check_compilation_status(bot_name: str, bot_code: str):
    """
    Checks the compile log for actual errors, ignoring JVM noise.
    Also checks if the code generation itself failed.
    """
    if bot_code.startswith("GENERATION_FAILED"):
        return False, bot_code

    compile_log_path = f"/arena/{bot_name}_compile.log"
    if not os.path.exists(compile_log_path):
        return True, "" 

    with open(compile_log_path, "r") as f:
        log_content = f.read()
        
    lines = log_content.splitlines()
    errors = [l for l in lines if l.strip() and not l.startswith("Picked up _JAVA_OPTIONS")]
    
    if errors:
        return False, "\n".join(errors)
    return True, ""

def generate_report(match_history, models, template_path, prompt_path):
    table = Table(title="🏆 Tournament Final Report 🏆", box=sys.modules['rich'].box.ROUNDED)
    table.add_column("Match #", justify="center", style="cyan")
    
    bot_names = list(models.keys())
    for bot in bot_names:
        table.add_column(f"{bot} ({models[bot]})", justify="right")

    totals = {bot: 0 for bot in bot_names}
    
    for match in match_history:
        row = [str(match["match_num"])]
        
        scores = match["results"]
        max_score = max(scores.values())
        
        for bot in bot_names:
            score = scores.get(bot, 0)
            if score == -1:
                score_str = "[red]DQ'd[/red]"
            elif score == max_score and score > 0:
                score_str = f"[bold green]🏆 {score}[/bold green]"
            else:
                score_str = f"[dim]{score}[/dim]"
                
            row.append(score_str)
            if score != -1:
                totals[bot] += score
        table.add_row(*row)

    table.add_section()
    total_row = ["TOTAL"]
    for bot in bot_names:
        total_row.append(f"[bold green]{totals[bot]}[/bold green]")
    table.add_row(*total_row)

    console.print("\n")
    console.print(table)
    
    with open("/arena/tournament_report.txt", "w") as f:
        f.write("Tournament Final Report\n")
        f.write("=======================\n\n")
        f.write(f"Template: {template_path}\n")
        f.write(f"Prompt:   {prompt_path}\n\n")
        header = f"{'Match #':<10}"
        for bot in bot_names:
            header += f"{bot:<25}"
        f.write(header + "\n")
        f.write("-" * len(header) + "\n")
        
        for match in match_history:
            line = f"{match['match_num']:<10}"
            scores = match["results"]
            max_score = max(scores.values())
            
            for bot in bot_names:
                score = scores.get(bot, 0)
                if score == -1:
                    score_str = "DQ'd"
                elif score == max_score and score > 0:
                    score_str = f"WIN ({score})"
                else:
                    score_str = f"LOSS ({score})"
                line += f"{score_str:<25}"
            f.write(line + "\n")
            
        f.write("-" * len(header) + "\n")
        footer = f"{'TOTAL':<10}"
        for bot in bot_names:
            footer += f"{totals[bot]:<25}"
        f.write(footer + "\n")

def main():
    while True:
        config = load_config()
        speed_run = os.environ.get("SPEED_RUN", "false").lower() == "true"
        
        session_ts = datetime.datetime.now().strftime("%Y%m%d_%H%M%S")
        session_dir = f"/arena/logs/{session_ts}_session"
        os.makedirs(session_dir, exist_ok=True)
        
        logging.basicConfig(
            filename=os.path.join(session_dir, "orchestrator.log"),
            level=logging.INFO,
            format="%(asctime)s [%(levelname)s] %(message)s",
            force=True  # Ensure logging is re-initialized for the new session
        )
        logging.info(f"Tournament session started with {len(config.get('models', {}))} models.")
        
        max_matches = config.get("max_matches", 10)
        num_rounds = config.get("num_rounds", 3)
        
        models = config.get("models", {})
        if not models:
            console.print("[bold red]No models found in config.yaml![/bold red]")
            break

        bot_history = {
            name: {"last_code": "", "last_score": 0, "needs_generation": True, "compile_attempts": 0, "disqualified": False} 
            for name in models
        }

        match_history = []
        completed_match_dirs = []

        template_path = config.get("template_path", "orchestrator/templates/v1_basic_template.java")
        prompt_path = config.get("prompt_path", "orchestrator/prompts/v1_full_class.txt")
        
        # Determine TPS based on template type
        is_advanced = "advanced" in template_path.lower()
        tps_config_key = "advanced_tps" if is_advanced else "tps"
        default_tps = 50 if is_advanced else 100
        tps = 10000 if speed_run else config.get(tps_config_key, default_tps)

        logging.info(f"Using template: {template_path}")
        logging.info(f"Using prompt: {prompt_path}")
        logging.info(f"Rounds per match: {num_rounds}")
        
        console.print(f"[bold cyan]Using Template:[/bold cyan] {template_path}")
        try:
            with open(template_path, "r") as f:
                template_content = f.read()
        except Exception as e:
            console.print(f"[bold red]Error loading template {template_path}: {e}[/bold red]")
            break

        console.print(f"[bold cyan]Using Prompt:[/bold cyan] {prompt_path}")
        try:
            with open(prompt_path, "r") as f:
                prompt_template = f.read()
        except Exception as e:
            console.print(f"[bold red]Error loading prompt {prompt_path}: {e}[/bold red]")
            break

        # INITIAL CLEANUP
        for bot_name in models.keys():
            log_path = f"/arena/{bot_name}_compile.log"
            if os.path.exists(log_path): os.remove(log_path)
        if os.path.exists("/arena/start_battle.flag"): os.remove("/arena/start_battle.flag")
        if os.path.exists("/arena/results.csv"): os.remove("/arena/results.csv")

        console.print("[bold green]🤖 Robocode AI Tournament Started 🤖[/bold green]")
        
        # Copy TelemetryRobot base class to the shared volume so bots can extend it
        os.makedirs("/arena/robots/aibots", exist_ok=True)
        telemetry_base = "orchestrator/templates/TelemetryRobot.java"
        if os.path.exists(telemetry_base):
            shutil.copy(telemetry_base, "/arena/robots/aibots/TelemetryRobot.java")
        
        console.print(f"Match Limit: {max_matches}")
        console.print(f"Rounds:      {num_rounds}")
        console.print(f"Models: {', '.join([f'{k}: {v}' for k, v in models.items()])}")
        
        match_num = 1
        try:
            while match_num <= max_matches:
                match_dir = os.path.join(session_dir, f"match_{match_num}")
                os.makedirs(match_dir, exist_ok=True)
                logging.info(f"Starting Match {match_num}")
                
                console.print(f"\n[bold blue]─── Match {match_num} ───[/bold blue]")
                
                # --- PHASE 1: CODE GENERATION ---
                for bot_name, model_tag in models.items():
                    if bot_history[bot_name]["disqualified"]:
                        continue
                    if not bot_history[bot_name]["needs_generation"]:
                        console.print(f"[bold cyan][Match {match_num}][/bold cyan] [bold yellow]{bot_name}[/bold yellow]: Ready (compiled successfully).")
                        continue

                    current_bot_template = template_content.replace("[NAME]", bot_name)
                    
                    prompt_to_send = prompt_template.replace("{bot_name}", bot_name).replace("{current_bot_template}", current_bot_template)
                    
                    reason = "Initial strategy generation."
                    ok, errors = check_compilation_status(bot_name, bot_history[bot_name]["last_code"])
                    
                    if not ok:
                        last_code = bot_history[bot_name]["last_code"]
                        feedback = f"\n\nCRITICAL ERROR: Your previous code FAILED TO COMPILE. Fix these exact Java errors:\n{errors}\n\nHere was your broken code:\n```java\n{last_code}\n```\nWrite the FULL working Java class now"
                        reason = "Fixing compilation errors."
                        prompt_to_send += feedback
                    elif match_num > 1:
                        last_score = bot_history[bot_name]["last_score"]
                        last_code = bot_history[bot_name]["last_code"]
                        feedback = f"\n\nFEEDBACK: You compiled successfully and scored {last_score} points in the last match.\n\nHere was your previous code:\n```java\n{last_code}\n```\n\nAnalyze it and write an improved version of the FULL Java class to score more points."
                        reason = f"Optimizing strategy (Last score: {last_score})."
                        prompt_to_send += feedback
                    
                    assembled_code, llm_code, raw_response = generate_robot(model_tag, bot_name, prompt_to_send, match_num, reason, template_content)
                    bot_history[bot_name]["last_code"] = assembled_code
                    
                    # Save data for persistent analysis
                    with open(os.path.join(match_dir, f"{bot_name}_prompt.txt"), "w") as f:
                        f.write(prompt_to_send)
                    with open(os.path.join(match_dir, f"{bot_name}_raw_response.txt"), "w") as f:
                        f.write(raw_response)
                    with open(os.path.join(match_dir, f"{bot_name}.java"), "w") as f:
                        f.write(assembled_code)
                    
                    with open(f"/arena/robots/aibots/{bot_name}.java", "w") as f:
                        f.write(assembled_code)

                # --- PHASE 2: BATTLE SIGNALING ---
                # IMPORTANT: Delete results.csv BEFORE signaling to avoid reading old results
                if os.path.exists("/arena/results.csv"):
                    os.remove("/arena/results.csv")
                    
                console.print(f"[bold yellow][Match {match_num}][/bold yellow] Signaling Engine to compile & battle...")
                bot_names = list(models.keys())
                create_match_file(bot_names[0], bot_names[1], num_rounds)
                
                # Clear logs for this attempt
                for bot_name in models.keys():
                    log_path = f"/arena/{bot_name}_compile.log"
                    if os.path.exists(log_path): os.remove(log_path)

                # Signal the engine
                with open("/arena/tps.config", "w") as f:
                    f.write(str(tps))
                open("/arena/start_battle.flag", "w").close()
                
                # --- PHASE 3: WAITING FOR ENGINE ---
                console.print(f"[bold yellow][Match {match_num}][/bold yellow] [dim]Waiting for Engine (Watch GUI if it opens)...[/dim]")
                while not os.path.exists("/arena/results.csv"):
                    if os.path.exists("/arena/stop.flag"):
                        console.print("[bold red]Stop flag detected. Terminating...[/bold red]")
                        return
                    time.sleep(1)

                # Functional Delay: Allow system to flush shared volume file
                time.sleep(0.5)
                
                # --- PHASE 4: RESULT ANALYSIS ---
                results_raw = ""
                for _ in range(3): # Retry up to 3 times
                    if os.path.exists("/arena/results.csv"):
                        with open("/arena/results.csv", "r") as f:
                            results_raw = f.read()
                        if results_raw.strip() != "":
                            break
                    time.sleep(0.2)
                
                battle_occurred = "COMPILATION_FAILED" not in results_raw and results_raw.strip() != ""
                current_results = {}
                match_aborted = False

                for bot_name in models.keys():
                    ok, errors = check_compilation_status(bot_name, bot_history[bot_name]["last_code"])
                    if not ok:
                        bot_history[bot_name]["compile_attempts"] += 1
                        
                        if errors:
                            with open(os.path.join(match_dir, f"{bot_name}_compile_error.log"), "w") as f:
                                f.write(errors)
                                
                        if bot_history[bot_name]["compile_attempts"] >= 5:
                            bot_history[bot_name]["disqualified"] = True
                            current_results[bot_name] = -1
                            logging.warning(f"Bot {bot_name} DISQUALIFIED after 5 compile failures.")
                            console.print(f"  [bold red]🚨 {bot_name} DISQUALIFIED (Failed to compile 5 times) 🚨[/bold red]")
                        else:
                            bot_history[bot_name]["needs_generation"] = True
                            match_aborted = True
                            logging.info(f"Bot {bot_name} failed to compile.")
                            console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold red]COMPILATION FAILED (Attempt {bot_history[bot_name]['compile_attempts']}/5)[/bold red]")
                            console.print(Text(errors, style="red dim"))
                    else:
                        if battle_occurred:
                            score = parse_results_for_bot(bot_name)
                            current_results[bot_name] = score
                            bot_history[bot_name]["last_score"] = score
                            console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold green]MATCH SUCCESS (Score: {score})[/bold green]")
                        else:
                            bot_history[bot_name]["needs_generation"] = False
                            console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold blue]READY (Waiting for opponent)[/bold blue]")

                if not battle_occurred and not match_aborted:
                    for bot_name in models.keys():
                        if bot_history[bot_name]["disqualified"]:
                            current_results[bot_name] = -1
                        else:
                            current_results[bot_name] = 150 # Default win
                            bot_history[bot_name]["last_score"] = 150
                            console.print(f"  [bold yellow]{bot_name}[/bold yellow]: [bold green]DEFAULT WIN (Opponent Disqualified)[/bold green]")
                    battle_occurred = True

                if battle_occurred and not match_aborted:
                    # Aggregate telemetry from all bots in the shared volume
                    aggregated_telemetry = []
                    bot_dir = "/arena/robots/aibots"
                    if os.path.exists(bot_dir):
                        for bot_name in models.keys():
                            data_log = os.path.join(bot_dir, f"{bot_name}.data", "telemetry.log")
                            if os.path.exists(data_log):
                                with open(data_log, "r") as f:
                                    aggregated_telemetry.extend(f.readlines())
                                # Clear the log for the next match
                                open(data_log, "w").close()

                    # Save the aggregated telemetry
                    telemetry_path = os.path.join(match_dir, "telemetry.log")
                    with open(telemetry_path, "w") as f:
                        if os.path.exists("/arena/battle.log"):
                            with open("/arena/battle.log", "r") as engine_log:
                                f.write(engine_log.read())
                            f.write("\n--- ROBOT TELEMETRY ---\n")
                        
                        f.writelines(aggregated_telemetry)
                    
                    logging.info(f"Saved aggregated telemetry log for Match {match_num}")
                    completed_match_dirs.append((match_num, match_dir))

                if match_aborted:
                    logging.info(f"Match {match_num} aborted due to compilation failures.")
                    console.print(f"[bold red][Match {match_num}][/bold red] Match aborted (Compilation Failure). Retrying Match {match_num}...")
                else:
                    logging.info(f"Match {match_num} finished.")
                    console.print(f"[bold green][Match {match_num}][/bold green] Match finished.")
                    match_history.append({"match_num": match_num, "results": current_results})
                    match_num += 1
                    for bot_name in models.keys():
                        bot_history[bot_name]["needs_generation"] = True
                        bot_history[bot_name]["compile_attempts"] = 0
                        bot_history[bot_name]["disqualified"] = False

                if speed_run:
                    console.print(f"[bold blue]Speed-run: Skipping cooldown...[/bold blue]")
                else:
                    pass

        except KeyboardInterrupt:
            console.print("\n[bold red]Interrupted by user. Generating report...[/bold red]")
            logging.warning("Tournament interrupted by user.")
        finally:
            if match_history:
                generate_report(match_history, models, template_path, prompt_path)
                if os.path.exists("/arena/tournament_report.txt"):
                    shutil.copy("/arena/tournament_report.txt", os.path.join(session_dir, "tournament_report.txt"))
                
                # Sequential Commentary
                if completed_match_dirs:
                    if "advanced" in template_path.lower():
                        commentary_model = config.get("commentary_model", "llama3.1:8b")
                        
                        # Memory Management: Unload bot models to make room for large commentary models
                        try:
                            # Use the actual model strings from the values
                            for bot_model in set(models.values()):
                                requests.post(f"{OLLAMA_URL}/api/generate", json={"model": bot_model, "keep_alive": 0}, timeout=5)
                            time.sleep(2) # Give Ollama a moment to reclaim memory
                        except:
                            pass

                        console.print("\n[bold yellow]🎬 Generating Match Commentary Sequentially 🎬[/bold yellow]")
                        for m_num, m_dir in completed_match_dirs:
                            console.print(f"[bold cyan]Match {m_num}:[/bold cyan] Generating script & audio...")
                            generate_commentary(m_dir, m_num, commentary_model, max_matches, match_history)
                    else:
                        console.print("\n[dim]Basic template detected. Skipping sequential commentary generation.[/dim]")
            else:
                console.print("[yellow]No matches completed. No report generated.[/yellow]")
                
            # Cleanup generated bot code
            bot_dir = "/arena/robots/aibots/"
            if os.path.exists(bot_dir):
                for f in os.listdir(bot_dir):
                    if f.endswith(".java") and f != "TelemetryRobot.java":
                        try:
                            os.remove(os.path.join(bot_dir, f))
                        except Exception as e:
                            console.print(f"[dim red]Error cleaning up {f}: {e}[/dim red]")
                console.print("[dim blue]Cleaned up generated bot code.[/dim blue]")
                
            console.print("[bold green]Tournament finished.[/bold green]")

        # --- INTERACTIVE RESTART LOOP ---
        console.print("\n" + "═" * 40)
        console.print("[bold yellow]Tournament Session Complete.[/bold yellow]")
        
        # Use standard print and input for better compatibility with Docker logs
        print("\nAction: [R]estart Tournament, [E]xit? ", end="", flush=True)
        try:
            choice = sys.stdin.readline().strip().lower()
        except Exception:
            break
            
        if choice != 'r':
            console.print("[bold green]Goodbye![/bold green]")
            break
        
        console.print("\n[bold blue]Reloading configuration and restarting session...[/bold blue]\n")

if __name__ == "__main__":
    main()
