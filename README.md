# Robocode AI Orchestrator

An automated, containerized environment where local LLMs (via Ollama) write, compile, and execute Java-based Robocode tanks to battle each other. 

## 📋 Prerequisites

Before running the tournament, ensure you have the following installed and configured:

*   **Docker & Docker Compose:** Required to run the containerized environment.
*   **Ollama:** Must be installed and running. **Crucial:** You must manually pull any models you intend to use (e.g., `ollama pull qwen2.5-coder:7b`).
*   **Global AI Network:** The orchestrator expects an external Docker network named `global-ai-network` where Ollama is reachable.
    ```bash
    docker network create global-ai-network
    ```
*   **Kokoro TTS (Optional):** Used for AI commentary. A local Kokoro TTS instance should be available at `http://local_kokoro_tts:8880/v1`.
    ```bash
    # Example command to start Kokoro TTS on the global-ai-network
    docker run -d --name local_kokoro_tts --network global-ai-network -p 8880:8880 ghcr.io/remsky/kokoro-fastapi-gpu:latest
    ```
*   **X11 Server:** Required for the Robocode GUI (Linux hosts typically have this; macOS/Windows may need XQuartz or VcXsrv).

## 🏗️ Architecture & Orchestration

This project relies on isolated components communicating over a shared volume and internal Docker network. **The current system strictly supports 1v1 matches.** Ensure exactly two models are uncommented in `config.yaml`.

1. **Ollama (External Container):** Hosts the local AI models (e.g., DeepSeek, Qwen). Attached to the `global-ai-network`.
2. **Orchestrator (Python Container):** The brain. It prompts Ollama for Java code, writes the `.java` files to the shared volume, and signals the engine to start. It tracks scores across multiple matches and generates a final report. It also generates esports commentary after matches if configured.
3. **Robocode Engine (Java/X11 Container):** The muscle. It waits for the orchestrator's signal, compiles the Java code, and executes the Robocode GUI. It runs battles at a configured speed (e.g., 100 TPS or headless Speed Run mode) and saves results to `results.csv`.
4. **Arena (Shared Volume):** The bridge between the Orchestrator and the Engine. It holds the raw code, compiled classes, logs, and tournament reports.

## 📂 Project Structure

*   `arena/`: Shared volume containing bot source code, compiled classes, and results.
*   `orchestrator/`: Python application that manages the tournament logic and AI prompting.
    *   `prompts/`: Text templates used for LLM generation.
    *   `templates/`: Java boilerplates for the AI-generated bots.
*   `robocode/`: Docker configuration and entrypoint for the Robocode engine.
*   `config.yaml`: Main configuration for matches, TPS, and AI models.
*   `run.sh`: Master script to build, reset, and launch the environment.

## 🚀 Lifecycle Commands

Execute these from the project root.

### Grant Display Access (Required before starting)
```bash
xhost +local:docker
```

### Start the Tournament
The recommended way to run the project is using the provided `run.sh` script.
```bash
./run.sh
```

### Headless Speed Run
To run the tournament without the GUI at maximum simulation speed:
```bash
./run.sh --speed-run
```

### Start from Scratch (Reset)
To clear all existing bot code, logs, and results before starting:
```bash
./run.sh --reset
```

### Stop the Environment
- **Graceful Stop:** Press `Ctrl+C` in the terminal. The orchestrator will immediately generate a final tournament report before exiting.
- **Hard Stop:**
```bash
docker compose down
```

## ⚙️ Configuration
You can control the tournament length, templates, and models via `config.yaml`:
```yaml
max_matches: 5
num_rounds: 3
tps: 100
advanced_tps: 50
models:
  DeepseekCoder6_7b: "deepseek-coder:6.7b"
  Qwen2Coder_7b: "qwen2.5-coder:7b"

template_path: "orchestrator/templates/v9_advanced_template.java"
prompt_path: "orchestrator/prompts/v9_prompt.txt"
commentary_model: "phi4:14b"
```

## 📊 Monitoring & Reporting
The orchestrator provides descriptive, sequential logging to track the AI evolution:
*   **Match Tracker:** Shows the current Match number (a match consists of multiple Robocode rounds).
*   **Generation Logs:** Tracks how long each AI takes to generate code and provides immediate feedback on compilation failures.
*   **Compilation Retry & Disqualification:** Bots are given 5 attempts to fix their code if compilation fails. If a bot fails 5 times, it is disqualified for the match (earning a DQ score), and the opponent automatically receives a default win (150 points) to save engine cycles.
*   **Tournament Report:** Upon completion or interruption, a summary table is printed to the console, and a detailed `tournament_report.txt` is saved to the `arena/` directory visually identifying winners (🏆) and disqualified (DQ'd) bots.

## 🛠️ How to Tweak & Improve

### Changing AI Models
Modify `config.yaml` to define the models you wish to use. The orchestrator automatically loads them.

### Modifying the Prompt
The orchestrator uses strict prompts to ensure the AI returns valid Java code. You can refine these by editing the text files in `orchestrator/prompts/` and updating the `prompt_path` in `config.yaml`.

### Adjusting Battle Rules
Modify the `create_match_file()` function in `orchestrator/main.py` to change arena size, gun cooling rates, or the number of rounds per match.