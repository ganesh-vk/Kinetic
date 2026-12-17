package app.kinetic.workout.data.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.data.local.dao.BodyweightEntryDao
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.domain.model.BodyweightEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant

class BodyweightEntryRepositoryImplTest {
    @Test
    fun `valid weight storage failure is not reported as invalid input`() = runTest {
        val dao = object : BodyweightEntryDao by FakeBodyweightDao(null) {
            override suspend fun insertEntry(entry: BodyweightEntryEntity) { error("private notes") }
        }
        val logger = app.kinetic.workout.core.logging.RecordingRepositoryLogger()
        val repository = BodyweightEntryRepositoryImpl(dao, logger = logger)
        val valid = BodyweightEntry("id", Instant.fromEpochMilliseconds(1_000), 70.0)
        assertEquals(AppResult.Error(app.kinetic.workout.core.result.DomainError.StorageError), repository.logEntry(valid))
        assertEquals(AppResult.Error(app.kinetic.workout.core.result.DomainError.BodyweightError.InvalidWeight), repository.logEntry(valid.copy(weightKg = Double.NaN)))
        assertEquals(listOf("Failed to log bodyweight entry (IllegalStateException)"), logger.messages)
    }
    @Test
    fun `update replaces existing entry under the same identity`() = runTest {
        val original = BodyweightEntryEntity("stable", Instant.fromEpochMilliseconds(1_000), 70.0, "old")
        val dao = FakeBodyweightDao(original)
        val repository = BodyweightEntryRepositoryImpl(dao)
        val updated = BodyweightEntry("stable", Instant.fromEpochMilliseconds(2_000), 72.0, "new")

        assertIs<AppResult.Success<Unit>>(repository.updateEntry(updated))

        assertEquals("stable", dao.entry?.id)
        assertEquals(Instant.fromEpochMilliseconds(2_000), dao.entry?.recordedAt)
        assertEquals(72.0, dao.entry?.weightKg)
        assertEquals(0, dao.deleteCount)
    }
}

private class FakeBodyweightDao(initial: BodyweightEntryEntity?) : BodyweightEntryDao {
    override suspend fun getLatestRecordedWeightKg(): Double? = entry?.weightKg
    var entry: BodyweightEntryEntity? = initial
    var deleteCount = 0

    override fun getAllEntries(): Flow<List<BodyweightEntryEntity>> = flowOf(listOfNotNull(entry))
    override suspend fun getEntryById(id: String): BodyweightEntryEntity? = entry?.takeIf { it.id == id }
    override suspend fun getEntriesInRange(start: Instant, end: Instant): List<BodyweightEntryEntity> = emptyList()
    override suspend fun insertEntry(entry: BodyweightEntryEntity) {
        this.entry = entry
    }
    override suspend fun insertEntries(entries: List<BodyweightEntryEntity>) {
        entry = entries.lastOrNull()
    }
    override suspend fun updateEntry(entry: BodyweightEntryEntity): Int {
        if (this.entry?.id != entry.id) return 0
        this.entry = entry
        return 1
    }
    override suspend fun deleteEntry(entry: BodyweightEntryEntity) {
        deleteCount++
        this.entry = null
    }
}
