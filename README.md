# Robocode AI Arena

A containerized arena where local LLMs (via [Ollama](https://ollama.com/)) write, compile, iteratively improve, and battle Java-based [Robocode](https://robocode.sourceforge.io/) tanks against each other — complete with 11 progressive bot templates, single-elimination tournament brackets, a global leaderboard, and optional AI esports commentary with [Kokoro TTS](https://github.com/remsky/kokoro-fastapi).

> Current local benchmark standings are tracked in [`arena/global_leaderboard.md`](arena/global_leaderboard.md).
> Published YouTube match bot code lives under [`published_bots/`](published_bots/) (see [`HANDOFF.md`](HANDOFF.md) for active season status and resume notes).

## Features

- **Iterative AI duels (1v1):** Two models generate Java tanks, fight across multiple rounds, receive their score/code (or exact `javac` errors) as feedback, and evolve their bots across matches.
- **Single-elimination brackets (`competition_mode`):** Run 4, 8, or 16 models through a randomized knockout bracket (Round of 16 → Quarter-finals → Semi-finals → Final) plus a Third-Place Playoff.
- **11-level template & prompt suite (`v1`–`v11`):** Benchmark models from zero-guidance minimalist bots up to non-blocking `TelemetryRobot` frameworks and API-cheat-sheet-guided generation.
- **Compilation safety net:** Automatic retry with `javac` error feedback (up to 2 attempts per match), rollback to the last working version, or disqualification (150-point default win for the opponent).
- **LLM reliability guardrails:** Strips `<think>` reasoning blocks, selects the largest fenced code block, sends `think: false` to Ollama, auto-retries on truncated generations (`num_predict` 2048 → 4096), uses `num_ctx: 8192` and `keep_alive: 30m`, and warns at startup if the active pair exceeds a ~7 GB VRAM budget.
- **Optional AI shoutcaster commentary:** On `advanced` / `TelemetryRobot` templates, parses JSON `[TELEMETRY]` events to generate a play-by-play script and MP3 audio via Kokoro TTS (`am_adam` voice).
- **Persistent logging & leaderboard:** Every session writes full prompts, raw LLM outputs, compiled `.java` files, compile logs, and `competition_report.md` under `arena/logs/<timestamp>_session/`.

## Architecture

Everything runs in two isolated Docker containers sharing the `./arena` volume:

1. **Orchestrator (`orchestrator/`):** Python 3.11 container that prompts Ollama, cleans/assembles Java bots (`package aibots;`), writes `match.battle`, triggers battles via flag files, updates the leaderboard, and optionally generates commentary.
2. **Robocode Engine (`robocode/`):** Temurin JDK 17 + Robocode 1.9.5.2 container that watches for `start_battle.flag`, compiles bots with `javac`, runs `robocode.sh` (GUI or headless `-nodisplay`), and writes `results.csv`.
3. **External services (`global-ai-network`):** Connects to your local Ollama container (`http://local_ollama:11434`) and optional Kokoro TTS container (`http://local_kokoro_tts:8880/v1`).

See [`LOGGING.md`](LOGGING.md) for the session log layout.

## Prerequisites

- **Docker & Docker Compose**
- **Ollama** reachable on the `global-ai-network` Docker network (container hostname `local_ollama`, or override `OLLAMA_BASE_URL` in `docker-compose.yml`). Pull the models you want to run first:
  ```bash
  docker network create global-ai-network
  ollama pull qwen3.5:4b
  ollama pull gemma3:4b
  ```
- **X11 / Xwayland** (only needed for live GUI battles; skip with `--speed-run`).
- **Kokoro TTS (optional)** for generated MP3 commentary:
  ```bash
  docker run -d --name local_kokoro_tts --network global-ai-network \
    -p 8880:8880 ghcr.io/remsky/kokoro-fastapi-gpu:latest
  ```

## Quick Start

```bash
# 1. Clone the repository
git clone https://github.com/toman92/robocode-ai.git
cd robocode-ai

# 2. (Optional) Swap in a ready-to-use 1v1 preset
#    Tier 1: ~12.3 GB | Tier 2: ~7.0 GB | Tier 3: ~5.1 GB
cp config.tier2.yaml config.yaml

# 3. Run headless at maximum speed (recommended for benchmarking)
./run.sh --speed-run

# Or run with the Robocode GUI (Linux X11/Xwayland)
xhost +local:docker
./run.sh

# Clean generated bots/logs/flags before a fresh run
./run.sh --reset --speed-run
```

Press `Ctrl+C` for a graceful stop, or run `docker compose down` to tear down containers.

## Configuration

Edit [`config.yaml`](config.yaml) to switch modes, models, templates, and battle parameters:

```yaml
competition_mode: false       # true = bracket knockout (4, 8, or 16 models in competition_models)
matches_per_pairing: 3        # iterative matches per bracket pairing
max_matches: 3                # iterative matches in standard 1v1 mode
num_rounds: 10                # Robocode rounds per match
tps: 100                      # turns per second (GUI mode)
advanced_tps: 50

models:                       # standard 1v1 mode requires EXACTLY 2 uncommented models
  YiCoder_9b: "yi-coder:9b" # 5.0 GB
  CodeGemma_7b: "codegemma:7b" # 5.0 GB

template_path: "orchestrator/templates/v11_api_robot_template.java"
prompt_path: "orchestrator/prompts/v11_prompt.txt"
commentary_model: "phi4:14b"
```

### Ready-to-Use Tier Presets

| Preset | Models | Approx. Combined Size | Notes |
| :--- | :--- | :--- | :--- |
| [`config.tier1.yaml`](config.tier1.yaml) | `qwen3.5:9b` + `granite4.2:8b` | ~12.3 GB | Best quality; triggers 7 GB VRAM warning on 8 GB GPUs |
| [`config.tier2.yaml`](config.tier2.yaml) | `qwen3.5:4b` + `gemma3:4b` | ~7.0 GB | Balanced default; stays within 7 GB threshold |
| [`config.tier3.yaml`](config.tier3.yaml) | `granite4.2:3b` + `qwen3.5:2b` | ~5.1 GB | Ultra-light and fast |

## Template & Prompt Suite (`v1`–`v11`)

Templates live in `orchestrator/templates/` with matching prompts in `orchestrator/prompts/`:

| Level | Template | Base Class | Focus |
| :--- | :--- | :--- | :--- |
| `v1` | `v1_minimal_template.java` | `Robot` | Minimalist, zero guidance |
| `v2` | `v2_very_basic_template.java` | `Robot` | Simple structure, minimal comments |
| `v3` | `v3_basic_clean_template.java` | `Robot` | Clean boilerplate, no example logic |
| `v4` | `v4_basic_template.java` | `Robot` | Standard boilerplate with examples |
| `v5` | `v5_avoid_inactive_template.java` | `Robot` | Anti-stalemate / inactivity handling |
| `v6` | `v6_sections_template.java` | `Robot` | Modular sections for strategy & helpers |
| `v7` | `v7_basic_pro_template.java` | `Robot` | Predictive aiming, wall avoidance, `getDistance()` |
| `v8` | `v8_advanced_clean_template.java` | `TelemetryRobot` | Non-blocking `AdvancedRobot`, clean base |
| `v9` | `v9_advanced_template.java` | `TelemetryRobot` | Non-blocking with examples & telemetry |
| `v10` | `v10_advanced_pro_template.java` | `TelemetryRobot` | Full non-blocking math/radar framework |
| `v11` | `v11_api_robot_template.java` | `Robot` | Pairs boilerplate with `robocode_api_robot.txt` cheat sheet |

API cheat sheets (`robocode_api_robot.txt` and `robocode_api_advanced.txt`) are automatically injected based on template class type and include anti-hallucination guidance for valid Robocode methods.

## Running Tests

Unit tests cover code parsing, `<think>` stripping, Ollama retry/context options, commentary generation, and VRAM footprint detection:

```bash
uv run --with pytest --with requests --with PyYAML --with rich --with openai \
  pytest orchestrator/tests/
```

## Security & Repo Hygiene

- Generated bots, session logs (`arena/logs/`), runtime databases (`robot.database`), backup archives, and `.env` files are gitignored.
- All LLM-generated Java code is compiled and executed inside an isolated container (`robocode-engine`).
- No API keys are required for local Ollama runs; future cloud provider keys belong in a gitignored `.env` file.

## Project Structure

```text
robocode-ai/
├── arena/                    # Shared volume (leaderboard tracked; logs/builds gitignored)
├── orchestrator/
│   ├── main.py               # Tournament loop, LLM calls, parsing, commentary
│   ├── prompts/              # v1–v11 prompts & Robocode API cheat sheets
│   ├── templates/            # TelemetryRobot + v1–v11 Java templates
│   └── tests/                # pytest unit test suite
├── robocode/
│   ├── Dockerfile            # JDK 17 + Robocode 1.9.5.2
│   ├── entrypoint.sh         # Flag sync, javac compilation, robocode.sh execution
│   └── robocode.properties   # Zero-delay round settings
├── config.yaml               # Active configuration
├── config.tier{1,2,3}.yaml   # Ready-to-use 1v1 model presets
├── docker-compose.yml        # Container wiring
└── run.sh                    # Host launcher (--reset, --speed-run)
```

## Roadmap

Planned next steps include a pluggable LLM provider layer for cloud models (e.g., GPT Luna, Claude Haiku), mixed local-vs-cloud benchmark tournaments, a standalone cross-session analytics tool, fixing `Avg Ticks/Match` reporting for non-telemetry templates, and Melee Mode (3+ bots).

## License

[MIT](LICENSE)
