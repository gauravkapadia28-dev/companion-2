# The crew

One OpenRouter key, three cheap robots: a **Planner** (DeepSeek), a **Builder** (DeepSeek) and a
**Reviewer** (GLM 5.3 Flash, a fraction of a cent per check, with an automatic fallback to DeepSeek
if its endpoint is busy).
`scripts/crew.py` runs them in a loop — plan, build, review — until the reviewer approves, then
stops so tokens aren't burned.

## Where to run it

On **your own computer**, not in any cloud tool — the script needs your key and it never leaves
your machine (it is read from an environment variable, never written anywhere).

1. Install Python 3 (macOS/Linux have it; Windows: `winget install Python.Python.3`).
2. Get the script: `git clone https://github.com/gauravkapadia28-dev/companion-2` (or download
   `scripts/crew.py` from the repo).
3. Put your key in your pocket:

   ```
   export OPENROUTER_API_KEY=sk-or-...      # macOS / Linux
   setx OPENROUTER_API_KEY "sk-or-..."      # Windows (once, then reopen the terminal)
   ```

4. Run it:

   ```
   cd companion-2/scripts
   python3 crew.py run "build a simpler companion app: character cards, chat, memory"
   ```

## Commands

| Command | What it does |
|---|---|
| `run "task"` | Full loop: plan → build → review → fix → review, up to 4 rounds |
| `plan "task"` | Just a plan, saved to `crew_out/plan.md` |
| `build "task" --plan crew_out/plan.md` | Just write the files |
| `build "task" --notes crew_out/review-round-1.md` | Rebuild, addressing review notes |
| `review "what to check" --file some/file.kt` | Just a second opinion |

Add context with `--file` (repeatable): `--file README.md --file core/src/...`.
(On Windows, use `python` instead of `python3`.)

## Output

Everything lands in `crew_out/`: `plan.md`, `round-N/` with the built files, and
`review-round-N.md`. Every call prints its token counts and cost as it happens.

## Budget

Planner and Builder use DeepSeek V4.1 Flash: about $0.30 per million words read and $1.20 per
million written at peak, half that off-peak. The Reviewer (GLM 5.3 Flash) costs pennies per pass.
A one-and-done build should land around $1–2 of credit.
