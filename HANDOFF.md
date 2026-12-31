# Robocode AI — Session Handoff

Operational state for resuming work cleanly in any fresh Antigravity (`agy`) session.
**Last updated:** 2026-12-30

## Quick Resume Checklist (Season 3 Ep 4–10)

1. **Wait for Gemini TTS daily quota reset** (midnight Pacific) — `gemini-2.5-pro-preview-tts` and `gemini-2.5-flash-preview-tts` both hit `429` daily caps on `2026-12-30` at `S3 Ep 4 r2_start.wav`.
2. **Do NOT use `gemini-3.8-flash-tts`** with the style preamble in `video/commentary.py` (it reads the prompt instruction aloud).
3. **Zero re-simulation needed** — all 10 Season 3 battles (`round_1..5.mp4`, `round_1..5_results.csv`, `token_usage.json`, `robots/aibots/*.java`) are already recorded in scratch.
4. Resume **Ep 4** from its 5 cached `.wav` clips in `video/out/20261230_s3_ep04_hydrogen_vs_sonnet/` (`vs.wav`, `strategy_script.wav`, `r1_start.wav`, `r1_early.wav`, `r1_mid.wav`).
5. Create `s3_ep5_config.json` through `s3_ep10_config.json` (strategy bullets already extracted in `task-1504.log`), assemble `16:9` + highlights-only `9:16` Shorts with tight `800×598` crop and `Orus` voice.
6. Copy & commit `published_bots/season_03/ep04..ep10/` + READMEs.
7. Upload & auto-schedule `Ep 4–10` starting **`2027-01-02 09:00 Europe/Dublin`** using:
   ```bash
   uv run --with google-api-python-client --with google-auth-oauthlib --with google-auth-httplib2 \
     python3 video/upload_youtube.py video/out/<episode_dir> --auto-schedule
   ```
   Then add each `16:9` video ID to the Season 3 playlist **`PLX9RqpENqIbU`** via `upload_youtube.add_to_playlist()`.
8. Commit & push updated `video/publish_schedule.json`.
9. Check in with Sean about **Season 4** (Royal Rumble / Melee free-for-all, tracked in Beart `RBC-36`).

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
| **4** | `Gemini4Hydrogen` vs `ClaudeSonnet56` (SF2 G1) | Sonnet `700–50` (`5–0R`) | Hydro `$0.02490` (`3,575`) · Sonnet `$0.07367` (`7,745`) | 5 `.wav` clips cached; hit TTS `429` on `r2_start.wav` |
| **5** | `Gemini4Hydrogen` vs `ClaudeSonnet56` (SF2 G2) | Sonnet `739–88` (`5–0R`, wins `2–0`) | Hydro `$0.04035` (`7,506`) · Sonnet `$0.07198` (`11,368`) | Recorded; needs config + assemble |
| **6** | `GPTLuna` vs `ClaudeSonnet56` (Final G1) | Sonnet `707–121` (`5–0R`) | Luna `$0.00116` (`3,957`) · Sonnet `$0.08760` (`13,014`) | Recorded; needs config + assemble |
| **7** | `GPTLuna` vs `ClaudeSonnet56` (Final G2) | Sonnet `695–105` (`5–0R`, CHAMP `2–0`) | Luna `$0.00122` (`3,982`) · Sonnet `$0.08014` (`13,000`) | Recorded; needs config + assemble |
| **8** | `Glm54` vs `Gemini4Hydrogen` (Bronze G1) | GLM `462–362` (`3–2R`) | GLM `$0.00841` (`5,079`) · Hydro `$0.04400` (`9,271`) | Recorded; needs config + assemble |
| **9** | `Glm54` vs `Gemini4Hydrogen` (Bronze G2) | Hydro `545–354` (`3–2R`, ties `1–1`) | GLM `$0.01442` (`5,575`) · Hydro `$0.04584` (`9,606`) | Recorded; needs config + assemble |
| **10** | `Glm54` vs `Gemini4Hydrogen` (Bronze G3) | Hydro `702–11` (`5–0R`, BRONZE `2–1`) | GLM `$0.01877` (`6,329`) · Hydro `$0.04063` (`8,937`) | Recorded; needs config + assemble |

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
