package app.kinetic.workout.data.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.local.dao.MeasurementDao
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.domain.model.BodyMeasurementValue
import app.kinetic.workout.domain.model.MeasurementCheckIn
import app.kinetic.workout.domain.model.MeasurementDefinition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class MeasurementRepositoryImplTest {
    @Test
    fun `definition and check-in storage failures are not reported as duplicates or invalid input`() = runTest {
        val dao = object : MeasurementDao by FakeMeasurementDao(emptyList()) {
            override suspend fun insertDefinition(definition: MeasurementDefinitionEntity) { error("private definition") }
            override suspend fun replaceCheckIn(checkIn: MeasurementCheckInEntity, values: List<MeasurementValueEntity>) {
                error("private notes and photo contents")
            }
        }
        val logger = app.kinetic.workout.core.logging.RecordingRepositoryLogger()
        val repository = MeasurementRepositoryImpl(dao, logger = logger)
        assertEquals(AppResult.Error(DomainError.StorageError), repository.createDefinition(MeasurementDefinition("id", "Custom", false, false, 0)))
        val checkIn = MeasurementCheckIn("id", Instant.fromEpochMilliseconds(1_000), notes = "Private note")
        assertEquals(AppResult.Error(DomainError.StorageError), repository.saveCheckIn(checkIn, false))
        assertEquals(AppResult.Error(DomainError.MeasurementError.InvalidCheckIn), repository.saveCheckIn(checkIn.copy(notes = null), false))
        assertEquals(2, logger.messages.size)
        assertEquals(listOf<Throwable?>(null, null), logger.throwables)
    }
    @Test
    fun `check-in validation requires positive finite uniquely defined values`() {
        val valid = MeasurementCheckIn(
            id = "check-in",
            recordedAt = Instant.parse("2026-01-01T00:00:00Z"),
            notes = null,
            values = listOf(BodyMeasurementValue("waist", 80.0)),
        )

        assertTrue(valid.isValid())
        assertFalse(valid.copy(values = emptyList()).isValid())
        assertFalse(valid.copy(values = listOf(BodyMeasurementValue("waist", 0.0))).isValid())
        assertFalse(valid.copy(values = listOf(BodyMeasurementValue("waist", Double.NaN))).isValid())
        assertFalse(valid.copy(values = valid.values + BodyMeasurementValue("waist", 81.0)).isValid())

        // Consolidated check-in tests:
        // Weight only
        assertTrue(valid.copy(values = emptyList(), weightKg = 75.5).isValid())
        assertFalse(valid.copy(values = emptyList(), weightKg = -5.0).isValid())
        assertFalse(valid.copy(values = emptyList(), weightKg = 0.0).isValid())
        assertFalse(valid.copy(values = emptyList(), weightKg = Double.NaN).isValid())

        // Photos only
        assertTrue(valid.copy(values = emptyList(), photoUris = listOf("/path/to/photo.jpg")).isValid())
        assertFalse(valid.copy(values = emptyList(), photoUris = listOf("   ")).isValid())

        // Notes only
        assertTrue(valid.copy(values = emptyList(), notes = "Felt great today").isValid())
        assertFalse(valid.copy(values = emptyList(), notes = "   ").isValid())

        // All combined
        assertTrue(valid.copy(weightKg = 76.0, photoUris = listOf("/path/photo.jpg"), notes = "Weekly check-in").isValid())
    }

    @Test
    fun `custom definitions are trimmed unique and archivable without deleting values`() = runTest {
        val dao = FakeMeasurementDao(BuiltInMeasurements.definitions)
        val repository = MeasurementRepositoryImpl(dao)
        val custom = MeasurementDefinition("calf", "  Left Calf  ", false, false, 4)

        assertIs<AppResult.Success<Unit>>(repository.createDefinition(custom))
        assertEquals("Left Calf", dao.getDefinition("calf")?.name)
        assertIs<AppResult.Error>(repository.createDefinition(custom.copy(id = "other", name = "left calf")))

        dao.replaceCheckIn(
            MeasurementCheckInEntity("check-in", Instant.parse("2026-01-01T00:00:00Z"), null),
            listOf(MeasurementValueEntity("check-in", "calf", 38.0)),
        )
        assertIs<AppResult.Success<Unit>>(repository.archiveDefinition("calf"))
        assertEquals(true, dao.getDefinition("calf")?.isArchived)
        assertEquals(38.0, dao.values.value.single().valueCm)
    }

    @Test
    fun `built-in definitions cannot be archived`() = runTest {
        val dao = FakeMeasurementDao(BuiltInMeasurements.definitions)
        val repository = MeasurementRepositoryImpl(dao)

        val result = assertIs<AppResult.Error>(repository.archiveDefinition("builtin-waist"))

        assertEquals(DomainError.MeasurementError.BuiltInDefinition, result.error)
        assertEquals(false, dao.getDefinition("builtin-waist")?.isArchived)
    }
}

private class FakeMeasurementDao(initialDefinitions: List<MeasurementDefinitionEntity>) : MeasurementDao {
    val definitions = MutableStateFlow(initialDefinitions)
    val checkIns = MutableStateFlow<List<MeasurementCheckInEntity>>(emptyList())
    val values = MutableStateFlow<List<MeasurementValueEntity>>(emptyList())

    override fun observeDefinitions(): Flow<List<MeasurementDefinitionEntity>> = definitions
    override fun observeCheckIns(): Flow<List<MeasurementCheckInEntity>> = checkIns
    override fun observeValues(): Flow<List<MeasurementValueEntity>> = values
    override suspend fun getDefinition(id: String) = definitions.value.firstOrNull { it.id == id }
    override suspend fun getDefinitions() = definitions.value
    override suspend fun getCheckIn(id: String) = checkIns.value.firstOrNull { it.id == id }
    override suspend fun insertDefinitions(definitions: List<MeasurementDefinitionEntity>) {
        val existing = this.definitions.value.mapTo(mutableSetOf()) { it.id }
        this.definitions.value += definitions.filter { it.id !in existing }
    }
    override suspend fun insertDefinition(definition: MeasurementDefinitionEntity) {
        definitions.value += definition
    }
    override suspend fun archiveDefinition(id: String): Int {
        val definition = getDefinition(id) ?: return 0
        if (definition.isBuiltIn) return 0
        definitions.value = definitions.value.map { if (it.id == id) it.copy(isArchived = true) else it }
        return 1
    }
    override suspend fun insertCheckIn(checkIn: MeasurementCheckInEntity) {
        checkIns.value = checkIns.value.filterNot { it.id == checkIn.id } + checkIn
    }
    override suspend fun insertValues(values: List<MeasurementValueEntity>) {
        this.values.value += values
    }
    override suspend fun deleteValues(checkInId: String) {
        values.value = values.value.filterNot { it.checkInId == checkInId }
    }
    override suspend fun deleteCheckIn(id: String): Int {
        val existed = checkIns.value.any { it.id == id }
        checkIns.value = checkIns.value.filterNot { it.id == id }
        values.value = values.value.filterNot { it.checkInId == id }
        return if (existed) 1 else 0
    }
}
