package com.companion2.module

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/**
 * The module's own record of the one companion shared in from the companion app.
 *
 * The companion app pushes a snapshot only when the owner taps Send (first share) or
 * Update (replace after confirming). Nothing is ever read from the companion app, pulled
 * in the background, or written back to it.
 *
 * Snapshot-derived fields ([snapshot]) are overwritten by an Update. App-private data
 * ([privateData]) is never touched by intake — it belongs to this app and survives every
 * Update byte-for-byte. [createdAt] and [updatedAt] are the entry's own markers.
 */
data class PluginEntry(
    val entryId: Long,
    val source: String,
    val snapshot: SessionSnapshot,
    val privateData: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Storage for the received companion entry. Deliberately separate from [ModuleStore]:
 * the entry is the stored copy of the shared snapshot, not variant session data.
 */
interface EntryStore {
    fun createEntry(source: String, snapshot: SessionSnapshot, privateData: String, at: Long): PluginEntry
    fun entry(entryId: Long): PluginEntry?
    fun entryBySource(source: String): PluginEntry?
    fun entries(): List<PluginEntry>
    fun updateSnapshot(entryId: Long, source: String, snapshot: SessionSnapshot, at: Long): PluginEntry?
    fun updatePrivateData(entryId: Long, privateData: String): PluginEntry?
}

class InMemoryEntryStore : EntryStore {
    private val entries = ConcurrentHashMap<Long, PluginEntry>()
    private var nextEntryId = 1L

    @Synchronized override fun createEntry(source: String, snapshot: SessionSnapshot, privateData: String, at: Long): PluginEntry {
        val id = nextEntryId++
        val entry = PluginEntry(id, source, snapshot, privateData, at, at)
        entries[id] = entry
        return entry
    }

    @Synchronized override fun entry(entryId: Long) = entries[entryId]
    @Synchronized override fun entryBySource(source: String) = entries.values.find { it.source == source }
    @Synchronized override fun entries() = entries.values.toList()

    @Synchronized override fun updateSnapshot(entryId: Long, source: String, snapshot: SessionSnapshot, at: Long): PluginEntry? {
        return entries[entryId]?.let {
            val updated = it.copy(source = source, snapshot = snapshot, updatedAt = at)
            entries[entryId] = updated
            updated
        }
    }

    @Synchronized override fun updatePrivateData(entryId: Long, privateData: String): PluginEntry? {
        return entries[entryId]?.let {
            val updated = it.copy(privateData = privateData)
            entries[entryId] = updated
            updated
        }
    }
}

/** Size and shape caps applied to the untrusted payload BEFORE anything is stored. */
object SnapshotLimits {
    const val MAX_PAYLOAD_BYTES = 256 * 1024
    const val MAX_MEMORIES = 40
    const val MAX_TRANSCRIPT = 20
    const val MAX_NAME = 256
    const val MAX_LABEL = 128
    const val MAX_STAGE = 64
    const val MAX_PERSONA_TEXT = 4096
    const val MAX_VOICE_NOTES = 8192
    const val MAX_MEMORY_TEXT = 2048
    const val MAX_TRANSCRIPT_TEXT = 8192
    const val MAX_COMPANION_ID = 128
    const val MAX_TIME = 4_102_444_800_000L // 2100-01-01T00:00:00Z
    const val SCHEMA_VERSION = 1
}

// Wire DTOs. Field names and defaults mirror IntimacyBridge.Snapshot in the companion app
// (which may omit default-valued fields when encoding). Unknown fields are rejected.
@Serializable
private data class WireSnapshot(
    @SerialName("schema_version") val schemaVersion: Int? = null,
    @SerialName("companion_id") val companionId: String? = null,
    val persona: WirePersona = WirePersona(),
    val relationship: WireRelationship = WireRelationship(),
    val memories: List<WireMemoryLine> = emptyList(),
    val recentTranscript: List<WireTranscriptLine> = emptyList(),
    val takenAt: Long,
)

@Serializable
private data class WirePersona(
    val name: String = "",
    val userName: String = "",
    val relationship: String = "close friend",
    val stage: String = "middle",
    val personality: String = "",
    val values: String = "",
    val interests: String = "",
    val voiceNotes: String = "",
)

@Serializable
private data class WireRelationship(
    val warmth: Int = 50,
    val trust: Int = 50,
    val stage: String = "middle",
    val notes: String = "",
)

@Serializable
private data class WireMemoryLine(
    val text: String,
    val kind: String = "fact",
    val importance: Int = 3,
    val createdAt: Long = 0,
)

@Serializable
private data class WireTranscriptLine(
    val role: String,
    val text: String,
    val at: Long,
)

sealed class IntakeResult {
    data class Valid(val snapshot: SessionSnapshot, val companionId: String?) : IntakeResult()
    data class Rejected(val reason: String) : IntakeResult()
}

/**
 * Validates the untrusted snapshot payload. Checks the size first, then parses strictly
 * (no leniency, no unknown fields) and bounds every field before anything can be stored.
 */
object SnapshotIntake {

    // Strict wire parser: do NOT reuse the lenient contractJson here.
    private val wireJson = Json { encodeDefaults = true }

    private val companionIdPattern = Regex("[A-Za-z0-9._:-]{1,${SnapshotLimits.MAX_COMPANION_ID}}")

    fun validate(raw: String): IntakeResult {
        if (raw.isBlank()) return IntakeResult.Rejected("empty payload")
        if (raw.toByteArray(Charsets.UTF_8).size > SnapshotLimits.MAX_PAYLOAD_BYTES) {
            return IntakeResult.Rejected("payload too large")
        }
        val wire = try {
            wireJson.decodeFromString(WireSnapshot.serializer(), raw)
        } catch (_: Exception) {
            return IntakeResult.Rejected("invalid snapshot schema")
        }

        val schemaVersion = wire.schemaVersion
        if (schemaVersion != null && schemaVersion != SnapshotLimits.SCHEMA_VERSION) {
            return IntakeResult.Rejected("unsupported schema version")
        }
        val companionId = wire.companionId
        if (companionId != null && !companionIdPattern.matches(companionId)) {
            return IntakeResult.Rejected("invalid companion id")
        }
        if (wire.takenAt !in 0..SnapshotLimits.MAX_TIME) {
            return IntakeResult.Rejected("invalid takenAt")
        }

        val persona = wire.persona
        if (persona.name.isBlank() || persona.name.length > SnapshotLimits.MAX_NAME) {
            return IntakeResult.Rejected("invalid persona name")
        }
        if (persona.userName.length > SnapshotLimits.MAX_NAME ||
            persona.relationship.length > SnapshotLimits.MAX_LABEL ||
            persona.stage.length > SnapshotLimits.MAX_STAGE ||
            persona.personality.length > SnapshotLimits.MAX_PERSONA_TEXT ||
            persona.values.length > SnapshotLimits.MAX_PERSONA_TEXT ||
            persona.interests.length > SnapshotLimits.MAX_PERSONA_TEXT ||
            persona.voiceNotes.length > SnapshotLimits.MAX_VOICE_NOTES
        ) {
            return IntakeResult.Rejected("persona field too long")
        }

        val relationship = wire.relationship
        if (relationship.warmth !in 0..100 || relationship.trust !in 0..100 ||
            relationship.stage.length > SnapshotLimits.MAX_STAGE ||
            relationship.notes.length > SnapshotLimits.MAX_PERSONA_TEXT
        ) {
            return IntakeResult.Rejected("invalid relationship")
        }

        if (wire.memories.size > SnapshotLimits.MAX_MEMORIES) {
            return IntakeResult.Rejected("too many memories")
        }
        for (m in wire.memories) {
            if (m.text.isBlank() ||
                m.text.length > SnapshotLimits.MAX_MEMORY_TEXT ||
                m.kind.length > SnapshotLimits.MAX_LABEL ||
                m.importance !in 0..10 ||
                m.createdAt !in 0..SnapshotLimits.MAX_TIME
            ) {
                return IntakeResult.Rejected("invalid memory line")
            }
        }

        if (wire.recentTranscript.size > SnapshotLimits.MAX_TRANSCRIPT) {
            return IntakeResult.Rejected("too many transcript lines")
        }
        for (t in wire.recentTranscript) {
            if ((t.role != "user" && t.role != "companion") ||
                t.text.length > SnapshotLimits.MAX_TRANSCRIPT_TEXT ||
                t.at !in 0..SnapshotLimits.MAX_TIME
            ) {
                return IntakeResult.Rejected("invalid transcript line")
            }
        }

        val snapshot = SessionSnapshot(
            persona = PersonaSnapshot(
                name = persona.name,
                userName = persona.userName,
                relationship = persona.relationship,
                stage = persona.stage,
                personality = persona.personality,
                values = persona.values,
                interests = persona.interests,
                voiceNotes = persona.voiceNotes,
            ),
            relationship = RelationshipState(
                warmth = relationship.warmth,
                trust = relationship.trust,
                stage = relationship.stage,
                notes = relationship.notes,
            ),
            memories = wire.memories.map { MemoryLine(it.text, it.kind, it.importance, it.createdAt) },
            recentTranscript = wire.recentTranscript.map { TranscriptLine(it.role, it.text, it.at) },
            takenAt = wire.takenAt,
        )
        return IntakeResult.Valid(snapshot, companionId)
    }
}

/** SEND = first share; UPDATE = replace the stored copy after the owner confirmed. */
enum class IntakeMode { SEND, UPDATE }

/** What the receive activity reports back to the companion app. */
sealed class Acceptance {
    data class Stored(val entry: PluginEntry, val replaced: Boolean) : Acceptance()
    data class Duplicate(val source: String) : Acceptance() {
        val message: String get() = "already have this companion; use Update to replace it"
    }
    data class Rejected(val reason: String) : Acceptance()
}

/**
 * Applies a pushed snapshot to the single stored companion slot.
 *
 * - SEND with nothing stored   -> store, OK.
 * - SEND with a copy stored    -> DUPLICATE (nothing changes).
 * - UPDATE with a copy stored  -> replace snapshot-derived fields only, OK.
 * - UPDATE with nothing stored -> store, OK.
 * - Invalid payload            -> REJECTED with a short reason; nothing is stored.
 */
class CompanionIntake(
    private val entryStore: EntryStore,
    private val clock: () -> Long,
) {
    fun accept(mode: IntakeMode, raw: String, now: Long = clock()): Acceptance {
        val validated = when (val result = SnapshotIntake.validate(raw)) {
            is IntakeResult.Rejected -> return Acceptance.Rejected(result.reason)
            is IntakeResult.Valid -> result
        }
        val source = validated.companionId ?: DEFAULT_SOURCE
        val existing = entryStore.entries().firstOrNull()
        return when (mode) {
            IntakeMode.SEND -> {
                if (existing != null) {
                    Acceptance.Duplicate(existing.source)
                } else {
                    Acceptance.Stored(entryStore.createEntry(source, validated.snapshot, "", now), replaced = false)
                }
            }
            IntakeMode.UPDATE -> {
                if (existing == null) {
                    Acceptance.Stored(entryStore.createEntry(source, validated.snapshot, "", now), replaced = false)
                } else {
                    val updated = entryStore.updateSnapshot(existing.entryId, source, validated.snapshot, now)
                    if (updated == null) Acceptance.Rejected("store update failed")
                    else Acceptance.Stored(updated, replaced = true)
                }
            }
        }
    }

    fun stored(): PluginEntry? = entryStore.entries().firstOrNull()

    companion object {
        /** Source key used when the payload carries no companion_id. */
        const val DEFAULT_SOURCE = "companion"
    }
}

/** The session port: a session starts from the stored, validated snapshot and nothing else. */
class StoredSnapshotPort(private val intake: CompanionIntake) : CompanionPort {
    override fun snapshot(now: Long): SessionSnapshot? = intake.stored()?.snapshot
}
