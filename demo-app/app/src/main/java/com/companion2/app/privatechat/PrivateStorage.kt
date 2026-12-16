package com.companion2.app.privatechat

import com.companion2.module.EntryStore
import com.companion2.module.GateStorage
import com.companion2.module.ModuleStore
import com.companion2.module.PluginEntry
import com.companion2.module.SessionOutcome
import com.companion2.module.SessionRecord
import com.companion2.module.SessionSnapshot
import com.companion2.module.Turn
import com.companion2.module.VariantRecord
import com.companion2.module.contractJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

// --- DTOs: the module's data classes are not @Serializable, so we mirror them here. ---

@Serializable
private data class VariantDto(
    val variantId: Long,
    val label: String? = null,
    val createdAt: Long,
    val lastUsedAt: Long,
)

@Serializable
private data class VariantsFile(
    val variants: List<VariantDto> = emptyList(),
    val nextVariantId: Long = 1L,
    val nextSessionId: Long = 1L,
    val nextTurnId: Long = 1L,
    val nextOutcomeId: Long = 1L,
)

@Serializable
private data class SessionDto(
    val id: Long,
    val variantId: Long,
    val startedAt: Long,
    val endedAt: Long? = null,
    val snapshotJson: String,
)

@Serializable
private data class TurnDto(
    val id: Long,
    val variantId: Long,
    val sessionId: Long,
    val role: String,
    val text: String,
    val at: Long,
)

@Serializable
private data class OutcomeDto(
    val id: Long,
    val variantId: Long,
    val closenessStep: Int,
    val stop: Boolean,
    val adultEmulated: Boolean = false,
    val createdAt: Long,
)

@Serializable
private data class VariantData(
    val sessions: List<SessionDto> = emptyList(),
    val turns: List<TurnDto> = emptyList(),
    val outcomes: List<OutcomeDto> = emptyList(),
    val kv: Map<String, String> = emptyMap(),
)

@Serializable
private data class GateData(
    val kv: Map<String, String> = emptyMap(),
)

private fun VariantRecord.toDto() = VariantDto(variantId, label, createdAt, lastUsedAt)
private fun VariantDto.toRecord() = VariantRecord(variantId, label, createdAt, lastUsedAt)

private fun SessionRecord.toDto() = SessionDto(id, variantId, startedAt, endedAt, snapshotJson)
private fun SessionDto.toRecord() = SessionRecord(id, variantId, startedAt, endedAt, snapshotJson)

private fun Turn.toDto() = TurnDto(id, variantId, sessionId, role, text, at)
private fun TurnDto.toRecord() = Turn(id, variantId, sessionId, role, text, at)

private fun SessionOutcome.toDto() = OutcomeDto(id, variantId, closenessStep, stop, adultEmulated, createdAt)
private fun OutcomeDto.toRecord() = SessionOutcome(id, variantId, closenessStep, stop, adultEmulated, createdAt)

/**
 * File-backed [ModuleStore]: one encrypted file per variant plus an encrypted index.
 * Every load fails closed — a missing or undecryptable file is treated as empty state,
 * never an exception. Deleting a variant shreds its file and destroys its key.
 *
 * Every mutating operation is guarded by [exists] so that operations against a deleted
 * variant are safe no-ops and never recreate the variant's file or metadata.
 */
class PrivateModuleStore(
    private val dir: File,
    private val storeCodec: VaultCodec,
    private val codecFor: (variantId: Long) -> VaultCodec,
) : ModuleStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val variantsFile = File(dir, "variants.json")
    private var meta: VariantsFile = loadMeta()
    private val cache = mutableMapOf<Long, VariantData>()

    init {
        dir.mkdirs()
    }

    private fun variantFile(variantId: Long) = File(dir, "variant-$variantId.json")

    /** Single source of truth for "does this variant still exist in metadata?". */
    private fun exists(variantId: Long): Boolean = meta.variants.any { it.variantId == variantId }

    private fun loadMeta(): VariantsFile {
        if (!variantsFile.exists()) return VariantsFile()
        val raw = runCatching { storeCodec.decrypt(variantsFile.readBytes()) }.getOrNull() ?: return VariantsFile()
        return runCatching { json.decodeFromString(VariantsFile.serializer(), raw.decodeToString()) }
            .getOrDefault(VariantsFile())
    }

    private fun saveMeta() {
        writeEncrypted(variantsFile, storeCodec, json.encodeToString(VariantsFile.serializer(), meta).encodeToByteArray())
    }

    private fun dataFor(variantId: Long): VariantData {
        cache[variantId]?.let { return it }
        val file = variantFile(variantId)
        val data = if (file.exists()) {
            val raw = runCatching { codecFor(variantId).decrypt(file.readBytes()) }.getOrNull()
            raw?.let { runCatching { json.decodeFromString(VariantData.serializer(), it.decodeToString()) }.getOrNull() }
                ?: VariantData()
        } else {
            VariantData()
        }
        cache[variantId] = data
        return data
    }

    private fun saveVariant(variantId: Long) {
        val data = cache[variantId] ?: return
        writeEncrypted(
            variantFile(variantId),
            codecFor(variantId),
            json.encodeToString(VariantData.serializer(), data).encodeToByteArray(),
        )
    }

    private fun writeEncrypted(file: File, codec: VaultCodec, plain: ByteArray) {
        dir.mkdirs()
        val enc = codec.encrypt(plain)
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeBytes(enc)
        if (!tmp.renameTo(file)) {
            file.writeBytes(enc)
            tmp.delete()
        }
    }

    @Synchronized
    override fun createVariant(label: String?, at: Long): VariantRecord {
        val id = meta.nextVariantId
        val record = VariantRecord(id, label, at, at)
        meta = meta.copy(variants = meta.variants + record.toDto(), nextVariantId = id + 1)
        saveMeta()
        cache[id] = VariantData()
        saveVariant(id)
        return record
    }

    @Synchronized
    override fun variants(): List<VariantRecord> = meta.variants.map { it.toRecord() }

    @Synchronized
    override fun variant(variantId: Long): VariantRecord? = meta.variants.find { it.variantId == variantId }?.toRecord()

    @Synchronized
    override fun deleteVariant(variantId: Long): Boolean {
        if (!exists(variantId)) return false
        // Shred: remove the ciphertext file, then destroy the key so leftover bytes are useless.
        variantFile(variantId).delete()
        codecFor(variantId).destroy()
        cache.remove(variantId)
        meta = meta.copy(variants = meta.variants.filterNot { it.variantId == variantId })
        saveMeta()
        return true
    }

    @Synchronized
    override fun markVariantUsed(variantId: Long, at: Long) {
        if (!exists(variantId)) return
        val idx = meta.variants.indexOfFirst { it.variantId == variantId }
        val updated = meta.variants.toMutableList().also { it[idx] = it[idx].copy(lastUsedAt = at) }
        meta = meta.copy(variants = updated)
        saveMeta()
    }

    @Synchronized
    override fun openSession(variantId: Long, s: SessionRecord): Long {
        if (!exists(variantId)) return 0L
        require(s.variantId == variantId) { "Session variantId mismatch" }
        val id = meta.nextSessionId
        meta = meta.copy(nextSessionId = id + 1)
        saveMeta()
        val data = dataFor(variantId)
        cache[variantId] = data.copy(sessions = data.sessions + s.copy(id = id).toDto())
        saveVariant(variantId)
        return id
    }

    @Synchronized
    override fun closeSession(variantId: Long, id: Long, endedAt: Long) {
        if (!exists(variantId)) return
        val data = dataFor(variantId)
        val idx = data.sessions.indexOfFirst { it.id == id }
        if (idx < 0) return
        val sessions = data.sessions.toMutableList().also { it[idx] = it[idx].copy(endedAt = endedAt) }
        cache[variantId] = data.copy(sessions = sessions)
        saveVariant(variantId)
    }

    @Synchronized
    override fun session(variantId: Long, id: Long): SessionRecord? =
        if (!exists(variantId)) null else dataFor(variantId).sessions.find { it.id == id }?.toRecord()

    @Synchronized
    override fun sessions(variantId: Long): List<SessionRecord> =
        if (!exists(variantId)) emptyList() else dataFor(variantId).sessions.map { it.toRecord() }

    @Synchronized
    override fun deleteSession(variantId: Long, sessionId: Long): Boolean {
        if (!exists(variantId)) return false
        val data = dataFor(variantId)
        if (data.sessions.none { it.id == sessionId }) return false
        val kv = data.kv.toMutableMap()
        kv.remove("spend.session.$sessionId")
        kv.remove("spend.session.$sessionId.unknown")
        cache[variantId] = data.copy(
            sessions = data.sessions.filterNot { it.id == sessionId },
            turns = data.turns.filterNot { it.sessionId == sessionId },
            kv = kv,
        )
        saveVariant(variantId)
        return true
    }

    @Synchronized
    override fun addTurn(variantId: Long, t: Turn): Long {
        if (!exists(variantId)) return 0L
        require(t.variantId == variantId) { "Turn variantId mismatch" }
        val id = meta.nextTurnId
        meta = meta.copy(nextTurnId = id + 1)
        saveMeta()
        val data = dataFor(variantId)
        cache[variantId] = data.copy(turns = data.turns + t.copy(id = id).toDto())
        saveVariant(variantId)
        return id
    }

    @Synchronized
    override fun turns(variantId: Long, sessionId: Long): List<Turn> =
        if (!exists(variantId)) emptyList()
        else dataFor(variantId).turns.filter { it.sessionId == sessionId }.map { it.toRecord() }

    @Synchronized
    override fun editTurn(variantId: Long, turnId: Long, text: String, at: Long): Turn? {
        if (!exists(variantId)) return null
        val data = dataFor(variantId)
        val idx = data.turns.indexOfFirst { it.id == turnId }
        if (idx < 0) return null
        val updated = data.turns[idx].copy(text = text, at = at)
        val turns = data.turns.toMutableList().also { it[idx] = updated }
        cache[variantId] = data.copy(turns = turns)
        saveVariant(variantId)
        return updated.toRecord()
    }

    @Synchronized
    override fun deleteTurn(variantId: Long, turnId: Long): Boolean {
        if (!exists(variantId)) return false
        val data = dataFor(variantId)
        if (data.turns.none { it.id == turnId }) return false
        cache[variantId] = data.copy(turns = data.turns.filterNot { it.id == turnId })
        saveVariant(variantId)
        return true
    }

    @Synchronized
    override fun addOutcome(variantId: Long, o: SessionOutcome): Long {
        if (!exists(variantId)) return 0L
        require(o.variantId == variantId) { "Outcome variantId mismatch" }
        val id = meta.nextOutcomeId
        meta = meta.copy(nextOutcomeId = id + 1)
        saveMeta()
        val data = dataFor(variantId)
        cache[variantId] = data.copy(outcomes = data.outcomes + o.copy(id = id).toDto())
        saveVariant(variantId)
        return id
    }

    @Synchronized
    override fun getOutcomes(variantId: Long): List<SessionOutcome> =
        if (!exists(variantId)) emptyList() else dataFor(variantId).outcomes.map { it.toRecord() }

    @Synchronized
    override fun get(variantId: Long, key: String): String? =
        if (!exists(variantId)) null else dataFor(variantId).kv[key]

    @Synchronized
    override fun put(variantId: Long, key: String, value: String?) {
        if (!exists(variantId)) return
        val data = dataFor(variantId)
        val kv = data.kv.toMutableMap()
        if (value == null) kv.remove(key) else kv[key] = value
        cache[variantId] = data.copy(kv = kv)
        saveVariant(variantId)
    }
}

/** File-backed [GateStorage]: gate state lives outside every variant namespace. */
class PrivateGateStorage(private val dir: File, private val gateCodec: VaultCodec) : GateStorage {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dir, "gate.json")
    private var data: GateData = load()

    private fun load(): GateData {
        if (!file.exists()) return GateData()
        val raw = runCatching { gateCodec.decrypt(file.readBytes()) }.getOrNull() ?: return GateData()
        return runCatching { json.decodeFromString(GateData.serializer(), raw.decodeToString()) }
            .getOrDefault(GateData())
    }

    private fun save() {
        dir.mkdirs()
        val enc = gateCodec.encrypt(json.encodeToString(GateData.serializer(), data).encodeToByteArray())
        val tmp = File(dir, "gate.json.tmp")
        tmp.writeBytes(enc)
        if (!tmp.renameTo(file)) {
            file.writeBytes(enc)
            tmp.delete()
        }
    }

    @Synchronized
    override fun get(key: String): String? = data.kv[key]

    @Synchronized
    override fun put(key: String, value: String?) {
        val kv = data.kv.toMutableMap()
        if (value == null) kv.remove(key) else kv[key] = value
        data = data.copy(kv = kv)
        save()
    }
}

@Serializable
private data class EntryDto(
    val entryId: Long,
    val source: String,
    val snapshotJson: String,
    val privateData: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Encrypted [EntryStore] holding the one companion shared in by companion-app.
 * Every load fails closed: a missing, undecryptable or unparseable file reads as "no
 * companion stored yet". The snapshot is stored in the validated contract shape.
 */
class PrivateEntryStore(private val dir: File, private val codec: VaultCodec) : EntryStore {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dir, "companion-entry.json")
    private var entry: PluginEntry? = load()

    private fun load(): PluginEntry? {
        if (!file.exists()) return null
        val raw = runCatching { codec.decrypt(file.readBytes()) }.getOrNull() ?: return null
        val dto = runCatching { json.decodeFromString(EntryDto.serializer(), raw.decodeToString()) }.getOrNull()
            ?: return null
        val snapshot = runCatching {
            contractJson.decodeFromString(SessionSnapshot.serializer(), dto.snapshotJson)
        }.getOrNull() ?: return null
        return PluginEntry(dto.entryId, dto.source, snapshot, dto.privateData, dto.createdAt, dto.updatedAt)
    }

    private fun save() {
        val e = entry
        if (e == null) {
            file.delete()
            return
        }
        dir.mkdirs()
        val dto = EntryDto(
            entryId = e.entryId,
            source = e.source,
            snapshotJson = contractJson.encodeToString(SessionSnapshot.serializer(), e.snapshot),
            privateData = e.privateData,
            createdAt = e.createdAt,
            updatedAt = e.updatedAt,
        )
        val enc = codec.encrypt(json.encodeToString(EntryDto.serializer(), dto).encodeToByteArray())
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeBytes(enc)
        if (!tmp.renameTo(file)) {
            file.writeBytes(enc)
            tmp.delete()
        }
    }

    @Synchronized
    override fun createEntry(source: String, snapshot: SessionSnapshot, privateData: String, at: Long): PluginEntry {
        val id = (entry?.entryId ?: 0L) + 1L
        val created = PluginEntry(id, source, snapshot, privateData, at, at)
        entry = created
        save()
        return created
    }

    @Synchronized
    override fun entry(entryId: Long): PluginEntry? = entry?.takeIf { it.entryId == entryId }

    @Synchronized
    override fun entryBySource(source: String): PluginEntry? = entry?.takeIf { it.source == source }

    @Synchronized
    override fun entries(): List<PluginEntry> = listOfNotNull(entry)

    @Synchronized
    override fun updateSnapshot(entryId: Long, source: String, snapshot: SessionSnapshot, at: Long): PluginEntry? {
        val current = entry?.takeIf { it.entryId == entryId } ?: return null
        val updated = current.copy(source = source, snapshot = snapshot, updatedAt = at)
        entry = updated
        save()
        return updated
    }

    @Synchronized
    override fun updatePrivateData(entryId: Long, privateData: String): PluginEntry? {
        val current = entry?.takeIf { it.entryId == entryId } ?: return null
        val updated = current.copy(privateData = privateData)
        entry = updated
        save()
        return updated
    }
}