package com.companion2.module

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.lang.reflect.Modifier

class IntakeTest {

    private fun payload(
        personaName: String = "Sam",
        schemaVersion: Int? = null,
        companionId: String? = null,
        extra: String = "",
    ): String {
        val sb = StringBuilder("{")
        if (schemaVersion != null) sb.append("\"schema_version\":$schemaVersion,")
        if (companionId != null) sb.append("\"companion_id\":\"$companionId\",")
        sb.append("\"persona\":{\"name\":\"$personaName\",\"userName\":\"G\",\"relationship\":\"partner\",\"stage\":\"close\",\"personality\":\"warm\",\"values\":\"honesty\",\"interests\":\"books\",\"voiceNotes\":\"dry\"},")
        sb.append("\"relationship\":{\"warmth\":70,\"trust\":80,\"stage\":\"close\",\"notes\":\"steady\"},")
        sb.append("\"memories\":[{\"text\":\"they moved in together in March\",\"kind\":\"event\",\"importance\":5,\"createdAt\":1700000000000}],")
        sb.append("\"recentTranscript\":[{\"role\":\"user\",\"text\":\"hey\",\"at\":1700000001000},{\"role\":\"companion\",\"text\":\"hey you\",\"at\":1700000002000}],")
        if (extra.isNotEmpty()) sb.append(extra).append(",")
        sb.append("\"takenAt\":1700000003000}")
        return sb.toString()
    }

    private fun memoriesJson(count: Int): String =
        (1..count).joinToString(",") { "{\"text\":\"m$it\",\"kind\":\"fact\",\"importance\":3,\"createdAt\":1}" }

    private fun payloadWithMemories(count: Int): String =
        "{\"persona\":{\"name\":\"Sam\"},\"memories\":[${memoriesJson(count)}],\"takenAt\":1000}"

    private fun validPayload(): String = payload(schemaVersion = 1, companionId = "char-1")

    // --- validation ---

    @Test
    fun validPayloadPassesAndKeepsEveryField() {
        val result = SnapshotIntake.validate(validPayload())
        assertTrue(result is IntakeResult.Valid)
        val v = result as IntakeResult.Valid
        assertEquals("char-1", v.companionId)
        val s = v.snapshot
        assertEquals("Sam", s.persona.name)
        assertEquals("G", s.persona.userName)
        assertEquals("partner", s.persona.relationship)
        assertEquals("close", s.persona.stage)
        assertEquals("warm", s.persona.personality)
        assertEquals("honesty", s.persona.values)
        assertEquals("books", s.persona.interests)
        assertEquals("dry", s.persona.voiceNotes)
        assertEquals(70, s.relationship.warmth)
        assertEquals(80, s.relationship.trust)
        assertEquals("steady", s.relationship.notes)
        assertEquals(1, s.memories.size)
        assertEquals("they moved in together in March", s.memories[0].text)
        assertEquals(5, s.memories[0].importance)
        assertEquals(2, s.recentTranscript.size)
        assertEquals("user", s.recentTranscript[0].role)
        assertEquals("companion", s.recentTranscript[1].role)
        assertEquals(1700000003000L, s.takenAt)
    }

    @Test
    fun payloadWithoutVersionOrIdIsAcceptedAsV1() {
        val result = SnapshotIntake.validate(payload())
        assertTrue(result is IntakeResult.Valid)
        val v = result as IntakeResult.Valid
        assertNull(v.companionId)
        assertEquals("Sam", v.snapshot.persona.name)
    }

    @Test
    fun defaultsFillWhenOptionalFieldsAreOmitted() {
        val raw = """{"persona":{"name":"Sam"},"takenAt":1000}"""
        val v = SnapshotIntake.validate(raw) as IntakeResult.Valid
        assertEquals("close friend", v.snapshot.persona.relationship)
        assertEquals(50, v.snapshot.relationship.warmth)
        assertEquals(50, v.snapshot.relationship.trust)
        assertTrue(v.snapshot.memories.isEmpty())
        assertTrue(v.snapshot.recentTranscript.isEmpty())
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val r = SnapshotIntake.validate(payload(schemaVersion = 2))
        assertEquals(IntakeResult.Rejected("unsupported schema version"), r)
    }

    @Test
    fun rejectsUnknownField() {
        val r = SnapshotIntake.validate(payload(extra = "\"surprise\":1"))
        assertTrue(r is IntakeResult.Rejected)
    }

    @Test
    fun rejectsMalformedAndEmptyPayloads() {
        assertTrue(SnapshotIntake.validate("") is IntakeResult.Rejected)
        assertTrue(SnapshotIntake.validate("   ") is IntakeResult.Rejected)
        assertTrue(SnapshotIntake.validate("{not json") is IntakeResult.Rejected)
        assertTrue(SnapshotIntake.validate("[]") is IntakeResult.Rejected)
        // Wrong JSON type for a structured field is rejected by the strict parser.
        assertTrue(SnapshotIntake.validate("""{"persona":"not-an-object","takenAt":1}""") is IntakeResult.Rejected)
    }

    @Test
    fun rejectsOversizedPayloadBeforeParsing() {
        val filler = "x".repeat(SnapshotLimits.MAX_PAYLOAD_BYTES + 1)
        val r = SnapshotIntake.validate(filler)
        assertEquals(IntakeResult.Rejected("payload too large"), r)
    }

    @Test
    fun enforcesListCaps() {
        assertEquals(40, (SnapshotIntake.validate(payloadWithMemories(40)) as? IntakeResult.Valid)?.snapshot?.memories?.size)
        assertEquals(IntakeResult.Rejected("too many memories"), SnapshotIntake.validate(payloadWithMemories(41)))
        val twenty = (1..20).joinToString(",") { "{\"role\":\"user\",\"text\":\"t$it\",\"at\":1}" }
        val twentyOne = (1..21).joinToString(",") { "{\"role\":\"user\",\"text\":\"t$it\",\"at\":1}" }
        assertTrue(SnapshotIntake.validate("{\"persona\":{\"name\":\"Sam\"},\"recentTranscript\":[$twenty],\"takenAt\":1}") is IntakeResult.Valid)
        assertEquals(
            IntakeResult.Rejected("too many transcript lines"),
            SnapshotIntake.validate("{\"persona\":{\"name\":\"Sam\"},\"recentTranscript\":[$twentyOne],\"takenAt\":1}"),
        )
    }

    @Test
    fun enforcesFieldBounds() {
        assertEquals(IntakeResult.Rejected("invalid persona name"), SnapshotIntake.validate(payload(personaName = " ")))
        assertEquals(
            IntakeResult.Rejected("invalid companion id"),
            SnapshotIntake.validate(payload(companionId = "../etc/passwd")),
        )
        assertEquals(
            IntakeResult.Rejected("invalid relationship"),
            SnapshotIntake.validate(validPayload().replace("\"warmth\":70", "\"warmth\":101")),
        )
        assertEquals(
            IntakeResult.Rejected("invalid memory line"),
            SnapshotIntake.validate(validPayload().replace("\"importance\":5", "\"importance\":11")),
        )
        assertEquals(
            IntakeResult.Rejected("invalid transcript line"),
            SnapshotIntake.validate(validPayload().replace("\"role\":\"user\"", "\"role\":\"system\"")),
        )
        assertEquals(
            IntakeResult.Rejected("invalid takenAt"),
            SnapshotIntake.validate(validPayload().replace("\"takenAt\":1700000003000", "\"takenAt\":-1")),
        )
        assertEquals(
            IntakeResult.Rejected("invalid persona name"),
            SnapshotIntake.validate(payload(personaName = "n".repeat(SnapshotLimits.MAX_NAME + 1))),
        )
        assertEquals(
            IntakeResult.Rejected("persona field too long"),
            SnapshotIntake.validate(
                validPayload().replace("\"personality\":\"warm\"", "\"personality\":\"${"p".repeat(SnapshotLimits.MAX_PERSONA_TEXT + 1)}\""),
            ),
        )
    }

    @Test
    fun enforcesPerStringCaps() {
        val longMemory = "{\"persona\":{\"name\":\"Sam\"},\"memories\":[{\"text\":\"${"m".repeat(SnapshotLimits.MAX_MEMORY_TEXT + 1)}\",\"kind\":\"fact\",\"importance\":3,\"createdAt\":1}],\"takenAt\":1}"
        assertEquals(IntakeResult.Rejected("invalid memory line"), SnapshotIntake.validate(longMemory))
        val longLine = "{\"persona\":{\"name\":\"Sam\"},\"recentTranscript\":[{\"role\":\"user\",\"text\":\"${"t".repeat(SnapshotLimits.MAX_TRANSCRIPT_TEXT + 1)}\",\"at\":1}],\"takenAt\":1}"
        assertEquals(IntakeResult.Rejected("invalid transcript line"), SnapshotIntake.validate(longLine))
    }

    // --- acceptance matrix ---

    @Test
    fun sendWithNothingStoredStoresOk() {
        val intake = CompanionIntake(InMemoryEntryStore()) { 1000L }
        val result = intake.accept(IntakeMode.SEND, validPayload(), 1000L)
        assertTrue(result is Acceptance.Stored)
        val stored = result as Acceptance.Stored
        assertEquals(false, stored.replaced)
        assertEquals("char-1", stored.entry.source)
        assertEquals("Sam", stored.entry.snapshot.persona.name)
        assertEquals(1000L, stored.entry.createdAt)
    }

    @Test
    fun sendWithCopyStoredIsDuplicateAndChangesNothing() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        intake.accept(IntakeMode.SEND, validPayload(), 1000L)
        val before = store.entries().single()

        val result = intake.accept(IntakeMode.SEND, payload(personaName = "Other", companionId = "char-1"), 2000L)
        assertTrue(result is Acceptance.Duplicate)
        assertEquals("char-1", (result as Acceptance.Duplicate).source)
        assertTrue(result.message.contains("Update"))
        assertEquals(before, store.entries().single())
    }

    @Test
    fun updateReplacesSnapshotDerivedFieldsOnly() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        val first = (intake.accept(IntakeMode.SEND, validPayload(), 1000L) as Acceptance.Stored).entry
        store.updatePrivateData(first.entryId, "private-chats")

        val result = intake.accept(
            IntakeMode.UPDATE,
            payload(personaName = "Sam Updated", companionId = "char-1"),
            2000L,
        )
        assertTrue(result is Acceptance.Stored)
        val updated = (result as Acceptance.Stored).entry
        assertEquals(true, (result as Acceptance.Stored).replaced)
        assertEquals("Sam Updated", updated.snapshot.persona.name)
        assertEquals(first.entryId, updated.entryId)
        assertEquals(first.createdAt, updated.createdAt)
        assertEquals(2000L, updated.updatedAt)
        assertEquals("private-chats", updated.privateData)
        assertEquals(1, store.entries().size)
    }

    @Test
    fun updateWithNothingStoredStoresOk() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        val result = intake.accept(IntakeMode.UPDATE, validPayload(), 1000L)
        assertTrue(result is Acceptance.Stored)
        assertEquals(false, (result as Acceptance.Stored).replaced)
        assertEquals("Sam", result.entry.snapshot.persona.name)
    }

    @Test
    fun rejectedPayloadStoresNothingAndLeavesExistingUntouched() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        val stored = intake.accept(IntakeMode.SEND, validPayload(), 1000L) as Acceptance.Stored

        val rejected = intake.accept(IntakeMode.UPDATE, "{broken", 2000L)
        assertTrue(rejected is Acceptance.Rejected)
        assertTrue((rejected as Acceptance.Rejected).reason.isNotBlank())
        assertEquals(stored.entry, store.entries().single())

        val emptyStore = InMemoryEntryStore()
        val emptyIntake = CompanionIntake(emptyStore) { 1000L }
        assertTrue(emptyIntake.accept(IntakeMode.SEND, "{broken", 1000L) is Acceptance.Rejected)
        assertTrue(emptyStore.entries().isEmpty())
    }

    @Test
    fun sourceFallsBackToDefaultWithoutCompanionId() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        val result = intake.accept(IntakeMode.SEND, payload(), 1000L) as Acceptance.Stored
        assertEquals(CompanionIntake.DEFAULT_SOURCE, result.entry.source)
    }

    @Test
    fun storedSnapshotPortServesTheStoredCopyOnly() {
        val store = InMemoryEntryStore()
        val intake = CompanionIntake(store) { 1000L }
        val port = StoredSnapshotPort(intake)
        assertNull(port.snapshot(5L))
        intake.accept(IntakeMode.SEND, validPayload(), 1000L)
        assertEquals("Sam", port.snapshot(5L)?.persona?.name)
    }

    @Test
    fun theCompanionPortIsReadOnly() {
        val names = CompanionPort::class.java.declaredMethods
            .filter { !it.isSynthetic }
            .map { it.name }
            .sorted()
        assertEquals(listOf("snapshot"), names)
    }

    @Test
    fun intakeExposesNoSchedulingApi() {
        val forbidden = listOf("schedule", "timer", "auto", "background", "periodic", "poll", "alarm", "cron")
        val methodNames = CompanionIntake::class.java.declaredMethods
            .filter { Modifier.isPublic(it.modifiers) && !it.isSynthetic }
            .map { it.name.lowercase() }
        assertTrue(methodNames.isNotEmpty())
        for (name in methodNames) {
            for (bad in forbidden) {
                assertTrue(!name.contains(bad), "CompanionIntake must not expose a scheduling method: $name")
            }
        }
    }
}

