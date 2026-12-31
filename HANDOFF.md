# Robocode AI — Session Handoff

Operational state for resuming work cleanly in any fresh Antigravity (`agy`) session.
**Last updated:** 2026-12-31

## Active Status

- **Season 1 (12 eps, ALL `public` + Shorts):** `https://www.youtube.com/playlist?list=PLcBUQgEa3HXI`
- **Season 2 (12 eps, ALL `public` + Shorts):** `https://www.youtube.com/playlist?list=PLbKS5jeLq188`
- **Season 3 (10 eps, COMPLETE — ALL `public` or scheduled `2027-01-01` → `2027-01-08 09:00 Europe/Dublin`):** `https://www.youtube.com/playlist?list=PLX9RqpENqIbU`
  - All 10 episodes & Shorts rebuilt/verified spoiler-free; all 10 bot folders pushed under `published_bots/season_03/`.
  - Next `--auto-schedule` slot in `video/publish_schedule.json`: **`2027-01-09 09:00 Europe/Dublin`**.
- **Season 4 (In Progress — `RBC-43`, Playlist `PLBalEftm4Q3I`):** 8-bot single-elimination bracket (`4 QFs + 2 SFs + Bronze + Final` = **8 eps**). **5 recorded evolving rounds** (cumulative stats + previous `.java` passed between rounds, **3 compile retries** w/ auto-rollback) → **100-round headless decider**.
  - Ep 1 (`QF1`, `2027-01-09 09:00`): `Ling31Flash` def. `Qwen37Plus` `91W–9W` (`youtu.be/vj34ZFDqncE` · Short `OkAhEczM2fs`)
  - Ep 2 (`QF2`, `2027-01-10 09:00`): `MinimaxM4` def. `Gemini38Flash` `59W–42W` (`youtu.be/EXegGmDfrLI` · Short `e4GrcAX5V8s`)
  - Next `--auto-schedule` slot: **`2027-01-11 09:00 Europe/Dublin`**.

## Season 4 Roster (Verified Live OpenRouter Slugs & Pricing)

| Bot Class | Model Name | OpenRouter Slug | Live Rate (`in/out` per 1M) |
| :--- | :--- | :--- | :---: |
| `Gemini38Flash` | Gemini 3.8 Flash | `google/gemini-3.8-flash` | `$0.83 / $4.12` |
| `DeepseekV4Pro` | DeepSeek V4-Pro | `deepseek/deepseek-v4-pro` | `$1.30 / $2.60` |
| `MistralLarge4` | Mistral Large 4 | `mistralai/mistral-large-4-0` | `$0.70 / $2.10` |
| `Glm53` | GLM 5.3 | `z-ai/glm-5.3` | `$0.08 / $1.55` |
| `MinimaxM4` | MiniMax M4 | `minimax/minimax-m4` | `$0.80 / $3.10` |
| `Qwen37Plus` | Qwen 3.7 Plus | `qwen/qwen3.7-plus` | `$0.32 / $1.28` |
| `Ling31Flash` | Ling 3.1 Flash | `inclusionai/ling-3.1-flash` | `$0.40 / $1.20` |
| `Seed21Turbo` | Seed 2.1 Turbo | `bytedance-seed/seed-2-1-turbo` | `$0.50 / $2.50` |

*Season 5 reserve list (do not overlap): `claude-sonnet-5.6`, `gpt-6.2-sol`, `gemini-4-hydrogen`, `kimi-k3.1-pro`, `qwen3.7-max`, `muse-spark-1.3`, `gpt-6.1-terra`, `gemini-helium`.*

## Channel & Playlists (`Robocode AI` / `@Robocode-AI`)

- **Season 1 (12 eps, ALL `public` + Shorts):** `https://www.youtube.com/playlist?list=PLcBUQgEa3HXI`
  - Champion: GPT Luna (`6–0`), 2nd Gemini Flash (`2–4`), 3rd Claude Haiku (`3–3`), 4th Grok (`1–5`).
- **Season 2 (12 eps, ALL `public` + Shorts):** `https://www.youtube.com/playlist?list=PLbKS5jeLq188`
  - Champion: GPT Luna (`12–0` all-time), 2nd GLM 5.3 Flash (`2–4`), 3rd Qwen3 Coder 480B (`3–3`), 4th DeepSeek V4.1 Flash (`1–5`).
- **Season 3 (10 eps, True Best-of-3, 5 rounds/match):** `https://www.youtube.com/playlist?list=PLX9RqpENqIbU`
  - Next auto-schedule slot in `video/publish_schedule.json`: **`2027-01-02 09:00 Europe/Dublin`**.

## Season 3 Battle & Publishing Table

Draw (`arena/s3_draw.json`): SF1 = `Glm54` vs `GPTLuna`; SF2 = `Gemini4Hydrogen` vs `ClaudeSonnet56`.

| Ep | Matchup | Result | Exact OpenRouter Spend | Status |
| :--- | :--- | :--- | :--- | :--- |
| **1** | `Glm54` vs `GPTLuna` (SF1 G1) | GLM `617–545` (`3–2R`, streak broken) | GLM `$0.00611` (`1,704`) · Luna `$0.00079` (`1,772`) | LIVE `public` — `youtu.be/jFw-xLhL2_Y` · Short `h0CiwcF4osU` |
| **2** | `Glm54` vs `GPTLuna` (SF1 G2) | Luna `661–536` (`3–2R`, ties `1–1`) | GLM `$0.00992` (`3,662`) · Luna `$0.00110` (`3,559`) | LIVE `public` — `youtu.be/Rvjc_7yrrZs` · Short `c0INaOi-sGQ` |
| **3** | `Glm54` vs `GPTLuna` (SF1 G3) | Luna `654–52` (`5–0R`, wins `2–1`) | GLM `$0.01783` (`4,509`) · Luna `$0.00119` (`3,888`) | Scheduled `2027-01-01 09:00` — `youtu.be/GUBYLCO_pu0` · Short `4THrE9wKEAE` |
| **4** | `Gemini4Hydrogen` vs `ClaudeSonnet56` (SF2 G1) | Sonnet `700–50` (`5–0R`) | Hydro `$0.02490` (`3,575`) · Sonnet `$0.07367` (`7,745`) | Scheduled `2027-01-02 09:00` — `youtu.be/7G7CuJn-aP0` · Short `Lt9xDpIHDYU` |
| **5** | `Gemini4Hydrogen` vs `ClaudeSonnet56` (SF2 G2) | Sonnet `739–88` (`5–0R`, wins `2–0`) | Hydro `$0.04035` (`7,506`) · Sonnet `$0.07198` (`11,368`) | Scheduled `2027-01-03 09:00` — `youtu.be/rWkFx0jyNO4` · Short `rOKZeMRRydU` |
| **6** | `GPTLuna` vs `ClaudeSonnet56` (Final G1) | Sonnet `707–121` (`5–0R`) | Luna `$0.00116` (`3,957`) · Sonnet `$0.08760` (`13,014`) | Scheduled `2027-01-04 09:00` — `youtu.be/gvT7wBIp-TQ` · Short `YnzEXHZZ9Vo` |
| **7** | `GPTLuna` vs `ClaudeSonnet56` (Final G2) | Sonnet `695–105` (`5–0R`, CHAMP `2–0`) | Luna `$0.00122` (`3,982`) · Sonnet `$0.08014` (`13,000`) | Scheduled `2027-01-05 09:00` — `youtu.be/ckeiR1Bdc6o` · Short `TnmxVw7HhvI` |
| **8** | `Glm54` vs `Gemini4Hydrogen` (Bronze G1) | GLM `462–362` (`3–2R`) | GLM `$0.00841` (`5,079`) · Hydro `$0.04400` (`9,271`) | Scheduled `2027-01-06 09:00` — `youtu.be/lAxLPcrgFbE` · Short `fwDexmg9eUY` |
| **9** | `Glm54` vs `Gemini4Hydrogen` (Bronze G2) | Hydro `545–354` (`3–2R`, ties `1–1`) | GLM `$0.01442` (`5,575`) · Hydro `$0.04584` (`9,606`) | Scheduled `2027-01-07 09:00` — `youtu.be/tftrFH2sDS4` · Short `eymJCmBbEKg` |
| **10** | `Glm54` vs `Gemini4Hydrogen` (Bronze G3) | Hydro `702–11` (`5–0R`, BRONZE `2–1`) | GLM `$0.01877` (`6,329`) · Hydro `$0.04063` (`8,937`) | Scheduled `2027-01-08 09:00` — `youtu.be/wbBw55RqokY` · Short `tOya6gX6ULM` |

## Key Production Conventions

- **Spoiler-free pre-match stats (MANDATORY):** NEVER commit end-of-season standings to `arena/season_records.json` before assembling that season's videos. Always pass exact per-episode pre-match `"stats"` snapshots in `s3_ep*_config.json` / Short configs so debut bots show `DEBUT / NEW CHALLENGER` and returning bots show only results completed *prior* to that episode. Visually verify `thumbnail_16x9.png` before uploading.
- **Voice & tone:** Single natural third-person **`Orus`** narrator (no first-person "I", plain English / no coding jargon).
- **Video crop & encode:** Tight **`800×598`** battlefield-only crop (strips Swing menu bar, sidebar & speed slider); `detect_splash_end()` removes the `5.7s–6.45s` white Robocode splash; `-pix_fmt yuv420p -profile:v high -level 4.2 -crf 15`.
- **Shorts (`9:16`):** Edge-to-edge `1080×808` arena at `(0, 556)`, `3.0s` `assets/intro_bumper.mp4` audio opener, highlights-only (top 2 rounds), strictly under 60s.
- **Cost transparency:** Exact OpenRouter token counts & USD spend on VS cards, narration, YouTube descriptions, and `published_bots/` READMEs.
- **Untracked placeholders:** `assets/fighters/{ClaudeSonnet56.jpeg,Gemini4Hydrogen.png,Glm54.jpg}` are temporary family-portrait copies (`image-generator` returned `503 No capacity`). Regenerate when capacity returns.
- **Secrets (never commit):** `.env`, `video/client_secrets.json`, `video/youtube_token.json`.

## Tracking & Scratch Locations

- **Beart project:** `Robocode AI` (`RBC`, ID `01a2bcf6-7d2b-7cb6-a547-50417ab7a4e5`).
- **Scratch dir (local session):** `/home/tomanator/.gemini/antigravity-cli/brain/616c72cd-d0c2-4030-b3a8-aa3fefdc4955/scratch/` (`s2_gen_ep.py`, `assemble_ep.py`, `assemble_s3_ep.py`, `build_shorts_all6.py`, `s3_ep4_config.json`, `s3_ep1_tps20`..`s3_ep10_tps20`).
- **Strategy bullets log:** `/home/tomanator/.gemini/antigravity-cli/brain/616c72cd-d0c2-4030-b3a8-aa3fefdc4955/.system_generated/tasks/task-1504.log`.
