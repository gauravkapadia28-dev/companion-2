package com.companion2.module

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SessionManager(
    private val port: CompanionPort,
    private val store: ModuleStore,
    private val gate: AdultGate,
    private val prompts: PromptPack,
    private val model: ModelClient,
    private val clock: () -> Long,
    private val policy: ModelPolicy = ModelPolicy.DEFAULT,
    private val config: ModuleConfig = ModuleConfig(),
    private val variantId: Long,
) {
    fun enter(now: Long = clock()): Long {
        gate.requireOpen(now)
        require(store.variant(variantId) != null) { "Variant $variantId does not exist" }

        val monthlySpend = monthlySpendUsd(now)
        if (monthlySpend >= policy.monthlyBudgetCapUsd) {
            error("monthly model budget cap exceeded")
        }
        
        val snapshot = port.snapshot(now)
            ?: error("the companion has no character yet; set one up in the companion app first")
        store.markVariantUsed(variantId, now)
        return store.openSession(variantId, SessionRecord(variantId = variantId, startedAt = now, snapshotJson = contractJson.encodeToString(SessionSnapshot.serializer(), snapshot)))
    }

    /**
     * Runs one model turn on an open session.
     *
     * The gate is checked FIRST, before the session lookup, before any turn is
     * recorded, and before any model call: a locked or lapsed module makes no
     * model calls, period (docs/review-2025-12-15.md C4).
     *
     * Lapse-in-session semantics:
     * - If the gate is closed at turn time, this call fails with the standard
     *   lock error. Nothing is written: no user turn, no companion turn, no
     *   store mutation, no model call. The session remains open in the store
     *   but is unusable until the gate re-opens.
     * - A session open across a lapse does NOT auto-close and sends nothing.
     *
     * A session whose `endedAt` is already set is rejected with an error and
     * nothing is written.
     *
     * Ordering and context window:
     * - Every pre-call check runs before the model call: gate, session lookup,
     *   ended check, pinned-model allowlist, monthly cap, per-session cap and
     *   the unknown-cost marker.
     * - The conversation sent to the model is a rolling window of the most
     *   recent prior turns: scanned newest-first, capped at [MAX_CONTEXT_TURNS]
     *   turns and [MAX_CONTEXT_CHARS] characters of role + text (the newest
     *   turn is always kept), restored to oldest-first order, with the current
     *   user text appended as the final user message.
     * - The user turn and the companion turn are recorded only AFTER a
     *   successful reply: a model exception writes nothing (no user turn, no
     *   spend, no month slice) and propagates.
     *
     * Cost enforcement (docs/review-2025-12-15.md H1/H2):
     * - Session spend is PERSISTED in the store (`spend.session.<id>`), so the
     *   per-session cap binds across process restarts.
     * - A refused turn writes nothing — no turns, no spend, no month slice.
     * - OpenRouter reports cost post-call, so the pre-call cap check refuses
     *   once recorded spend already meets `perSessionCostCapUsd`. A single
     *   call may therefore overshoot the cap by at most one reply (bounded by
     *   `generationMaxTokens()`); the reconciliation below refuses the NEXT turn.
     * - An unknown cost (`ModelReply.costUsd < 0`, P10) fails closed: the
     *   reply is kept (it already happened) but NO spend is recorded and the
     *   next turn is refused until the operator clears the marker.
     * - The SOFT limits (P17) never block a turn — they only feed
     *   [spendStatus] for the module UI to surface.
     */
    suspend fun turn(sessionId: Long, userText: String, now: Long = clock()): String {
        val session = requireTurnAllowed(sessionId, now)

        val snapshot = contractJson.decodeFromString(SessionSnapshot.serializer(), session.snapshotJson)
        val prior = store.turns(variantId, sessionId)

        // Rolling context window: newest-first scan, capped by turn count and
        // role+text characters; the newest turn is always kept. Restored to
        // oldest-first order before mapping to chat roles.
        val window = contextWindow(prior)

        val conversation = window.map { t ->
            ChatMessage(
                role = if (t.role == ROLE_USER) "user" else "assistant",
                content = t.text,
            )
        } + ChatMessage("user", userText)

        val system = buildSystem(snapshot, renderHistory(window, snapshot))
        val reply = model.complete(
            model = policy.pinnedModel,
            system = system,
            messages = conversation,
            maxTokens = generationMaxTokens(),
            temperature = generationTemperature(),
        )
        recordReplySpend(sessionId, reply, now)
        store.addTurn(variantId, Turn(variantId = variantId, sessionId = sessionId, role = ROLE_USER, text = userText, at = now))
        store.addTurn(variantId, Turn(variantId = variantId, sessionId = sessionId, role = ROLE_COMPANION, text = reply.text, at = now))
        return reply.text
    }

    /**
     * Opens a session with a short in-character greeting, once.
     *
     * Returns null (never throws) when the gate is closed, the session is
     * missing or ended, or the session already has turns. A cached greeting
     * (kv [KEY_GREETING]) is replayed as a companion turn without a model
     * call. Otherwise the greeting is generated once with an empty history and
     * cached; a model exception returns null and writes nothing.
     */
    suspend fun ensureGreeting(sessionId: Long, now: Long = clock()): Turn? {
        if (!gate.isOpen(now)) return null
        val session = store.session(variantId, sessionId) ?: return null
        if (session.endedAt != null) return null
        if (store.turns(variantId, sessionId).isNotEmpty()) return null

        val cached = store.get(variantId, KEY_GREETING)
        if (!cached.isNullOrBlank()) {
            return recordGreetingTurn(sessionId, cached, now)
        }

        val snapshot = contractJson.decodeFromString(SessionSnapshot.serializer(), session.snapshotJson)
        val system = buildSystem(snapshot, "")
        val reply = try {
            model.complete(
                model = policy.pinnedModel,
                system = system,
                messages = listOf(ChatMessage("user", GREETING_CUE)),
                maxTokens = minOf(generationMaxTokens(), 200),
                temperature = generationTemperature(),
            )
        } catch (e: Exception) {
            return null
        }
        if (reply.text.isBlank()) return null
        recordReplySpend(sessionId, reply, now)
        store.put(variantId, KEY_GREETING, reply.text)
        return recordGreetingTurn(sessionId, reply.text, now)
    }

    /**
     * Regenerates the last companion turn.
     *
     * Runs the same pre-call checks as [turn] (gate, session, ended, allowlist,
     * monthly cap, per-session cap, unknown-cost marker) and throws the same
     * errors. The session's last turn must be a companion turn preceded by a
     * user turn. The system prompt and windowed conversation are rebuilt from
     * the turns up to and including that preceding user turn; the companion
     * turn is replaced in place via [ModuleStore.editTurn]. A model exception
     * propagates and writes nothing beyond what already existed.
     */
    suspend fun regenerate(sessionId: Long, now: Long = clock()): String {
        val session = requireTurnAllowed(sessionId, now)
        val turns = store.turns(variantId, sessionId)
        val last = turns.lastOrNull()
        require(last != null && last.role == ROLE_COMPANION) { "no companion turn to regenerate" }
        val priorTurns = turns.dropLast(1)
        val precedingUser = priorTurns.lastOrNull()
        require(precedingUser != null && precedingUser.role == ROLE_USER) {
            "no user turn before the companion turn"
        }

        val snapshot = contractJson.decodeFromString(SessionSnapshot.serializer(), session.snapshotJson)
        val window = contextWindow(priorTurns)
        val conversation = window.map { t ->
            ChatMessage(
                role = if (t.role == ROLE_USER) "user" else "assistant",
                content = t.text,
            )
        }
        val system = buildSystem(snapshot, renderHistory(window, snapshot))
        val reply = model.complete(
            model = policy.pinnedModel,
            system = system,
            messages = conversation,
            maxTokens = generationMaxTokens(),
            temperature = generationTemperature(),
        )
        recordReplySpend(sessionId, reply, now)
        store.editTurn(variantId, last.id, reply.text, now)
        return reply.text
    }

    /**
     * Writes the module's private memory note for a finished session.
     *
     * This is the module's own memory of past sessions and never leaves the
     * app. It is fail-soft: returns null (never throws, writes nothing) when
     * the gate is closed, the prompt pack ships no `memory_summary.txt`, the
     * session is missing or has no turns, the pinned model is not allowlisted,
     * a budget cap is already met, or an unknown-cost marker is set. A model
     * exception returns null and writes nothing.
     *
     * Works for an ended session — that is the normal call site, right after
     * [exit]. Cost is booked exactly like [turn]: an unknown cost sets the
     * fail-closed marker and returns null; otherwise session spend and the
     * month slice are recorded. A blank reply returns null (spend already
     * recorded). On success the trimmed note is appended to the private memory
     * list (capped at [MAX_PRIVATE_MEMORY_ENTRIES], oldest dropped first) and
     * returned.
     */
    suspend fun summarizeSession(sessionId: Long, now: Long = clock()): String? {
        if (!gate.isOpen(now)) return null
        val template = prompts.memorySummary ?: return null
        val session = store.session(variantId, sessionId) ?: return null
        if (policy.pinnedModel !in policy.allowlist) return null
        if (monthlySpendUsd(now) >= policy.monthlyBudgetCapUsd) return null
        if (sessionSpendUsd(sessionId) >= policy.perSessionCostCapUsd) return null
        if (store.get(variantId, sessionUnknownKey(sessionId)) != null) return null
        val turns = store.turns(variantId, sessionId)
        if (turns.isEmpty()) return null

        val snapshot = runCatching {
            contractJson.decodeFromString(SessionSnapshot.serializer(), session.snapshotJson)
        }.getOrNull() ?: return null

        val transcript = turns.joinToString("\n") { t ->
            val name = if (t.role == ROLE_USER) {
                snapshot.persona.userName.ifBlank { "You" }
            } else {
                snapshot.persona.name.ifBlank { "Them" }
            }
            "$name: ${t.text}"
        }
        val system = PromptPack.fill(
            template,
            mapOf(
                "persona" to renderPersona(snapshot),
                "transcript" to transcript,
            ),
        )

        val reply = try {
            model.complete(
                model = policy.pinnedModel,
                system = system,
                messages = listOf(ChatMessage("user", SUMMARY_CUE)),
                maxTokens = minOf(generationMaxTokens(), 200),
                temperature = generationTemperature(),
            )
        } catch (e: Exception) {
            return null
        }

        if (reply.costUsd < 0.0) {
            // Unknown cost (P10): fail closed, record no spend, keep no note.
            store.put(variantId, sessionUnknownKey(sessionId), "1")
            return null
        }
        store.put(variantId, sessionSpendKey(sessionId), (sessionSpendUsd(sessionId) + reply.costUsd).toString())
        recordSpend(reply.costUsd, now)

        if (reply.text.isBlank()) return null
        val summary = reply.text.trim()
        val entries = (privateMemory() + summary).takeLast(MAX_PRIVATE_MEMORY_ENTRIES)
        store.put(
            variantId,
            KEY_PRIVATE_MEMORY,
            contractJson.encodeToString(ListSerializer(String.serializer()), entries),
        )
        return summary
    }

    /**
     * Edits a user turn's text. No gate check and no model call. The session
     * must exist and not be ended; only a [ROLE_USER] turn in that session is
     * editable. Returns null if the turn is missing or not a user turn.
     */
    fun editUserTurn(sessionId: Long, turnId: Long, text: String, now: Long = clock()): Turn? {
        val session = store.session(variantId, sessionId) ?: error("no session $sessionId")
        check(session.endedAt == null) { "session $sessionId has already ended" }
        val turn = store.turns(variantId, sessionId).firstOrNull { it.id == turnId } ?: return null
        if (turn.role != ROLE_USER) return null
        return store.editTurn(variantId, turnId, text, now)
    }

    /**
     * Deletes a turn. No gate check and no model call. The session must exist
     * and not be ended.
     */
    fun deleteTurn(sessionId: Long, turnId: Long): Boolean {
        val session = store.session(variantId, sessionId) ?: error("no session $sessionId")
        check(session.endedAt == null) { "session $sessionId has already ended" }
        return store.deleteTurn(variantId, turnId)
    }

    /** Deletes a session and everything scoped to it (variant-scoped, existence-guarded). */
    fun deleteSession(sessionId: Long): Boolean = store.deleteSession(variantId, sessionId)

    /**
     * Clears the unknown-cost marker for a session so turns may resume.
     * Returns true if the variant exists; never throws.
     */
    fun clearUnknownCost(sessionId: Long, now: Long = clock()): Boolean {
        if (store.variant(variantId) == null) return false
        store.put(variantId, sessionUnknownKey(sessionId), null)
        return true
    }

    /**
     * Closes the session and records its outcome — the Colder/Same/Warmer
     * rating ([closenessStep]), an internal [stop] marker and the internal
     * [adultEmulated] latch. Nothing leaves this app: the one-way split has no
     * outbound channel at all, and [exit] deliberately does NOT consult the
     * gate, so a session open across a lapse still closes normally.
     */
    fun exit(
        sessionId: Long,
        closenessStep: Int = 0,
        stop: Boolean = false,
        adultEmulated: Boolean = false,
        now: Long = clock()
    ) {
        val session = store.session(variantId, sessionId) ?: error("no session $sessionId")
        // Exit-side lifecycle guard: an already-closed session is never closed
        // again — no endedAt overwrite, no duplicate outcome.
        check(session.endedAt == null) { "session $sessionId has already ended" }
        store.closeSession(variantId, sessionId, now)

        val outcome = SessionOutcome(
            variantId = variantId,
            closenessStep = closenessStep,
            stop = stop,
            adultEmulated = adultEmulated,
            createdAt = now
        )
        store.addOutcome(variantId, outcome)
    }

    fun spendUsd(): Double = store.get(variantId, KEY_SPEND)?.toDoubleOrNull() ?: 0.0

    /** Public read accessor for the current month-to-date spend. */
    fun monthSpendUsd(now: Long = clock()): Double = monthlySpendUsd(now)

    /** Effective generation temperature: kv override (0.0..1.5) else [ModuleConfig.temperature]. */
    fun generationTemperature(): Double {
        val raw = store.get(variantId, KEY_GEN_TEMPERATURE)?.toDoubleOrNull()
        return raw?.coerceIn(0.0, 1.5) ?: config.temperature
    }

    /** Effective max tokens: kv override (100..1600) else [ModuleConfig.maxTokens]. */
    fun generationMaxTokens(): Int {
        val raw = store.get(variantId, KEY_GEN_MAX_TOKENS)?.toIntOrNull()
        return raw?.coerceIn(100, 1600) ?: config.maxTokens
    }

    /** Stores a coerced temperature override, or clears it when null. */
    fun setGenerationTemperature(value: Double?) {
        store.put(variantId, KEY_GEN_TEMPERATURE, value?.coerceIn(0.0, 1.5)?.toString())
    }

    /** Stores a coerced max-tokens override, or clears it when null. */
    fun setGenerationMaxTokens(value: Int?) {
        store.put(variantId, KEY_GEN_MAX_TOKENS, value?.coerceIn(100, 1600)?.toString())
    }

    /**
     * Spend levels against the soft limits and hard caps in [ModelPolicy]
     * (P17). A soft limit WARNS only — [SessionManager.turn] never blocks on
     * it; the hard caps still refuse as before. Surfacing is the module UI's
     * job (same responsibility split as [approver]): poll this and show the
     * owner a "nearing budget" notice. The reply text of [turn] is never
     * prefixed with spend warnings — it is stored verbatim as a turn.
     */
    fun spendStatus(sessionId: Long, now: Long = clock()): SpendStatus {
        val sessionSpend = sessionSpendUsd(sessionId)
        val monthlySpend = monthlySpendUsd(now)
        return SpendStatus(
            sessionSpendUsd = sessionSpend,
            monthSpendUsd = monthlySpend,
            // Boundary per channel mirrors the operative check in [turn]:
            // the per-session cap refuses at >=, the monthly cap at >=.
            sessionLevel = level(sessionSpend, policy.perSessionSoftLimitUsd, policy.perSessionCostCapUsd, hardInclusive = true),
            monthLevel = level(monthlySpend, policy.monthlySoftLimitUsd, policy.monthlyBudgetCapUsd, hardInclusive = true),
        )
    }

    private fun level(spend: Double, soft: Double, hard: Double, hardInclusive: Boolean): SpendLevel {
        val hardHit = if (hardInclusive) spend >= hard else spend > hard
        return when {
            hardHit -> SpendLevel.HARD_EXCEEDED
            spend >= soft -> SpendLevel.SOFT_EXCEEDED
            else -> SpendLevel.OK
        }
    }

    /**
     * Shared pre-call checks for [turn] and [regenerate]: gate, session lookup,
     * ended check, pinned-model allowlist, monthly cap, per-session cap and the
     * unknown-cost marker. Throws the same errors in the same order.
     */
    private fun requireTurnAllowed(sessionId: Long, now: Long): SessionRecord {
        gate.requireOpen(now)
        val session = store.session(variantId, sessionId) ?: error("no session $sessionId")
        check(session.endedAt == null) { "session $sessionId has already ended" }

        require(policy.pinnedModel in policy.allowlist)

        // Monthly budget cap is enforced here as well as in [enter]: a
        // long-lived session must not keep calling after the month is spent.
        val monthlySpend = monthlySpendUsd(now)
        if (monthlySpend >= policy.monthlyBudgetCapUsd) {
            error("monthly model budget cap exceeded")
        }

        // Per-session cap, read from the persisted spend (restart-safe).
        if (sessionSpendUsd(sessionId) >= policy.perSessionCostCapUsd) {
            error("per-session cost cap exceeded")
        }
        // Fail closed on unknown cost from a previous reply (see KDoc above).
        check(store.get(variantId, sessionUnknownKey(sessionId)) == null) {
            "session $sessionId has an unaccounted model cost; further turns are refused"
        }
        return session
    }

    /**
     * Rolling context window: newest-first scan, capped by turn count and
     * role+text characters; the newest turn is always kept. Restored to
     * oldest-first order.
     */
    private fun contextWindow(prior: List<Turn>): List<Turn> {
        val window = mutableListOf<Turn>()
        var chars = 0
        for (t in prior.asReversed()) {
            val cost = t.role.length + t.text.length
            if (window.isNotEmpty()) {
                if (window.size >= MAX_CONTEXT_TURNS) break
                if (chars + cost > MAX_CONTEXT_CHARS) break
            }
            window.add(t)
            chars += cost
        }
        window.reverse()
        return window
    }

    /** Renders the bounded history block from the same window sent to the model. */
    private fun renderHistory(window: List<Turn>, snapshot: SessionSnapshot): String =
        window.joinToString("\n") {
            val name = if (it.role == ROLE_USER) {
                snapshot.persona.userName.ifBlank { "You" }
            } else {
                snapshot.persona.name.ifBlank { "Them" }
            }
            "$name: ${it.text}"
        }

    /**
     * The module's private memory of past sessions, decoded from kv
     * [KEY_PRIVATE_MEMORY] (a JSON array of strings). Empty on any error.
     */
    private fun privateMemory(): List<String> = runCatching {
        val raw = store.get(variantId, KEY_PRIVATE_MEMORY)
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            contractJson.decodeFromString(ListSerializer(String.serializer()), raw)
        }
    }.getOrDefault(emptyList())

    /**
     * Renders the memories block for the system prompt: the current snapshot
     * memories, plus — when the module has private memory of past sessions —
     * a blank line, the private-conversations heading and one line per entry.
     */
    private fun renderMemories(snapshot: SessionSnapshot): String {
        val base = snapshot.memories.joinToString("\n") { "- ${it.text}" }
        val private = privateMemory()
        if (private.isEmpty()) return base
        val block = "From your private conversations:\n" +
            private.joinToString("\n") { "- $it" }
        return if (base.isEmpty()) block else "$base\n\n$block"
    }

    /** Builds the session system prompt with the given (already bounded) history. */
    private fun buildSystem(snapshot: SessionSnapshot, history: String): String =
        PromptPack.fill(prompts.sessionSystem, mapOf(
            "persona" to renderPersona(snapshot),
            "relationship" to renderRelationship(snapshot),
            "memories" to renderMemories(snapshot),
            "transcript" to snapshot.recentTranscript.joinToString("\n") { "${it.role}: ${it.text}" },
            "history" to history,
        ))

    /**
     * Books a successful reply's cost. Unknown cost (P10) sets the fail-closed
     * marker and records no spend; otherwise session spend and month slice are
     * updated.
     */
    private fun recordReplySpend(sessionId: Long, reply: ModelReply, now: Long) {
        if (reply.costUsd < 0.0) {
            // Unknown cost (P10): the reply already happened, so keep it, but
            // record NO spend anywhere and refuse the next turn (fail closed).
            store.put(variantId, sessionUnknownKey(sessionId), "1")
        } else {
            store.put(variantId, sessionSpendKey(sessionId), (sessionSpendUsd(sessionId) + reply.costUsd).toString())
            recordSpend(reply.costUsd, now)
        }
    }

    private fun recordGreetingTurn(sessionId: Long, text: String, now: Long): Turn {
        val turn = Turn(variantId = variantId, sessionId = sessionId, role = ROLE_COMPANION, text = text, at = now)
        val id = store.addTurn(variantId, turn)
        return turn.copy(id = id)
    }

    private fun sessionSpendUsd(sessionId: Long): Double =
        store.get(variantId, sessionSpendKey(sessionId))?.toDoubleOrNull() ?: 0.0

    private fun monthlySpendUsd(now: Long): Double =
        store.variants().sumOf { v ->
            val raw = store.get(v.variantId, monthKey(now))
            if (raw == null) 0.0 else raw.toDoubleOrNull() ?: error("unparseable monthly spend for variant ${v.variantId}")
        }

    private fun recordSpend(cost: Double, now: Long) {
        // Per-variant lifetime spend...
        store.put(variantId, KEY_SPEND, (spendUsd() + cost).toString())
        // ...and the per-variant month-to-date slice the budget cap reads.
        val month = monthKey(now)
        val current = store.get(variantId, month)?.toDoubleOrNull() ?: 0.0
        store.put(variantId, month, (current + cost).toString())
    }

    private fun monthKey(now: Long): String {
        // UTC for determinism; java.time desugaring is an integration-phase concern.
        // Takes the caller's timestamp so a turn is always booked in the month
        // it happened, not the month the process is running in.
        return Instant.ofEpochMilli(now)
            .atZone(ZoneId.of("UTC"))
            .format(DateTimeFormatter.ofPattern("yyyy-MM"))
    }

    private fun renderPersona(s: SessionSnapshot): String = buildString {
        appendLine("name: ${s.persona.name}")
        appendLine("you text with: ${s.persona.userName}")
        appendLine("relationship: ${s.persona.relationship} (${s.persona.stage})")
        if (s.persona.personality.isNotBlank()) appendLine("personality: ${s.persona.personality}")
        if (s.persona.values.isNotBlank()) appendLine("values: ${s.persona.values}")
        if (s.persona.interests.isNotBlank()) appendLine("interests: ${s.persona.interests}")
        if (s.persona.voiceNotes.isNotBlank()) appendLine("voice: ${s.persona.voiceNotes}")
    }.trim()

    private fun renderRelationship(s: SessionSnapshot): String = buildString {
        appendLine("warmth: ${s.relationship.warmth}")
        appendLine("trust: ${s.relationship.trust}")
        appendLine("stage: ${s.relationship.stage}")
        if (s.relationship.notes.isNotBlank()) appendLine("notes: ${s.relationship.notes}")
    }.trim()

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_COMPANION = "companion"
        const val KEY_SPEND = "spend.totalUsd"

        /** Cached greeting text (variant-scoped). */
        const val KEY_GREETING = "greeting"

        /** Private-memory toggle (variant-scoped). */
        const val KEY_PRIVATE_MEMORY = "privateMemory"

        /** Generation overrides (variant-scoped). */
        const val KEY_GEN_TEMPERATURE = "gen.temperature"
        const val KEY_GEN_MAX_TOKENS = "gen.maxTokens"

        /** Cue sent to the model to open a conversation in character. */
        const val GREETING_CUE = "(Open the conversation in character with a short greeting.)"

        /** Cue sent to the model to write the private memory note for a session. */
        const val SUMMARY_CUE = "(Write the memory note now.)"

        /** Rolling context window caps: max prior turns and max role+text chars sent to the model. */
        const val MAX_CONTEXT_TURNS = 24
        const val MAX_CONTEXT_CHARS = 6000

        /** Cap on the module's private memory entries; oldest dropped first. */
        const val MAX_PRIVATE_MEMORY_ENTRIES = 8

        /** Persisted per-session spend; the per-session cap reads this back. */
        fun sessionSpendKey(sessionId: Long) = "spend.session.$sessionId"

        /** Set when a reply came back with an unknown cost; fails the session closed. */
        fun sessionUnknownKey(sessionId: Long) = "spend.session.$sessionId.unknown"
    }
}

@Serializable
data class ModuleConfig(
    val maxTokens: Int = 800,
    val temperature: Double = 0.9,
)

/** Soft limit = warning only; hard cap = [SessionManager.turn] refuses. */
enum class SpendLevel { OK, SOFT_EXCEEDED, HARD_EXCEEDED }

data class SpendStatus(
    val sessionSpendUsd: Double,
    val monthSpendUsd: Double,
    val sessionLevel: SpendLevel,
    val monthLevel: SpendLevel,
)