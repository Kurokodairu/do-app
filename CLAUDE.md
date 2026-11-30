# SnoteS

Linux handwriting notes app: OneNote-style notebooks, lecture-PDF annotation with a writing margin beside each slide, later handwriting-to-text and chat. Built in Rust on Rnote's ink engine.

Full plan, decisions and roadmap: `docs/PLAN.md`. Read the relevant section before starting a new phase or changing the data model.

## Current status

Phase 0 (validation spike). Work through the Phase 0 checklist in `docs/PLAN.md` one item at a time.

## Stack (decided, don't revisit without asking)

- Rust, GTK4 via gtk-rs.
- `rnote-engine` and `rnote-compose` as git dependencies pinned to tag `v0.14.2` of https://github.com/flxzt/rnote. They are not on crates.io.
- Reuse Rnote's PDF rendering path (hayro since 0.14); don't add another PDF library.
- Linux/Wayland only. Target machine: Lenovo Yoga 7 14IRL8 with pen, Arch, Hyprland. No Windows or macOS work.
- AI: OpenRouter API for transcription and chat while testing, behind a `Transcriber` trait so a local Ollama backend can be swapped in later.
- Licence: GPL-3.0-or-later (required by rnote-engine).

## Architecture rules

- Every call into rnote-engine goes through one adapter module. Upstream API is not stable.
- Never block the GTK main thread on disk-heavy work, network or AI calls.
- Storage is plain files, one folder per page. Every JSON file has `"schema": N`; any format change needs a migration and a test.
- A page is a list of rows. Row = slide ref (deck path + page number) + extra height + strokes stored relative to the row's top.
- Stroke points keep x, y, pressure and time.
- Elastic rows grow only on pen-up, never mid-stroke. Rows below shift; the view stays anchored to the row being written in.
- `.cache/` (thumbnails, SQLite FTS index) is derived and must be rebuildable. Never treat it as source of truth.
- Ink is the source of truth; transcripts are a derived layer and never replace ink.

## Secrets

- Read the OpenRouter key from the `OPENROUTER_API_KEY` environment variable. Never commit, print or log keys.

## Commands

- Build: `cargo build`
- Test: `cargo test`
- Lint: `cargo clippy --all-targets -- -D warnings`
- Format: `cargo fmt`

Run fmt, clippy and tests before every commit.

## Working style

- Small, reviewable steps. Explain any new dependency in the commit message.
- Claude can't test pen feel. After changing input or rendering code, list exactly what to try by hand on the Yoga.
- Don't prepare PRs or issues for flxzt/rnote: its CONTRIBUTING doesn't accept contributions mainly written by an LLM. Work around upstream limits in the adapter module instead.
