package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.planshare.PlanImportPreview

data class PlanImportResult(
    val planId: String,
    val templateCount: Int,
    val exerciseCount: Int,
)

/** Plan-only export/import boundary.  Import writes never mutate through this preview API. */
interface PlanTransferRepository {
    suspend fun exportPlan(planId: String): AppResult<String>

    suspend fun previewImport(contents: String): AppResult<PlanImportPreview>

    suspend fun importPlan(preview: PlanImportPreview): AppResult<PlanImportResult>
}
