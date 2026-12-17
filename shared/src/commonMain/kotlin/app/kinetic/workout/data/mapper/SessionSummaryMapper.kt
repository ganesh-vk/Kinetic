package app.kinetic.workout.data.mapper

import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.domain.model.SessionSummary
import kotlin.time.Duration.Companion.seconds

fun SessionSummaryEntity.toDomain(): SessionSummary =
    SessionSummary(
        sessionId = sessionId,
        totalSets = totalSets,
        completedSets = completedSets,
        totalVolumeKg = totalVolumeKg,
        duration = durationSeconds?.seconds,
        personalRecordsHit = personalRecordsHit,
        startedAt = startedAt,
        completedAt = completedAt,
    )

fun SessionSummary.toEntity(): SessionSummaryEntity =
    SessionSummaryEntity(
        sessionId = sessionId,
        totalSets = totalSets,
        completedSets = completedSets,
        totalVolumeKg = totalVolumeKg,
        durationSeconds = duration?.inWholeSeconds,
        personalRecordsHit = personalRecordsHit,
        startedAt = startedAt,
        completedAt = completedAt,
    )
