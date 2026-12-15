# P6 — Model policy machinery (STUB — details arrive when the panel expands)

Repo: companion-2. Prerequisite: none. Spec: `docs/variant-isolation.md`
section "Model policy" and `docs/contract.md` section "Model access".
Owner decision of record: **v1 pins ONE vetted model; auto-rotation is OFF.**
This prompt builds the machinery only; the weekly refresh stays a manual report.

## Task (deliberately minimal — expand later, not now)

1. A `ModelPolicy` config type: pinned model id, the OpenRouter base URL
   (already used by `ModelClient.kt`), an allowlist of approved
   model/provider ids (start with exactly one entry), and the budget fields
   (`perSessionCostCap`, `monthlyBudgetCap`).
2. Fail-closed checks in the session path: model id not on the allowlist → no
   call; per-session cost estimate over cap → no call; monthly spend (from
   module spend records) over cap → no session. A failed model call fails the
   session; it never retries into a non-allowlisted host.
3. A `weeklyRefreshReport()` that compares the pinned model against
   OpenRouter's `/models` list (cheapest-above-threshold logic can be a TODO)
   and prints a manual report. **No automatic switching.**

## Tests

- Non-allowlisted model id → no network call attempted (recording fake).
- Cap exceeded → session refused, spend record unchanged.
- Refresh report never mutates the pinned model.

JVM only. When the owner expands the panel (ToS-reviewed allowlist, quality
threshold, ZDR verification), extend THIS file's checklist and the `ModelPolicy`
type — do not grow the session path.
