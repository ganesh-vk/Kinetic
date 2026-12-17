package app.kinetic.workout.domain.usecase.plan

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.domain.repository.PlanImportResult
import app.kinetic.workout.domain.repository.PlanTransferRepository

class ExportPlanUseCase(private val repository: PlanTransferRepository) {
    suspend operator fun invoke(planId: String): AppResult<String> = repository.exportPlan(planId)
}

class PreviewPlanImportUseCase(private val repository: PlanTransferRepository) {
    suspend operator fun invoke(contents: String): AppResult<PlanImportPreview> = repository.previewImport(contents)
}

class ImportPlanUseCase(private val repository: PlanTransferRepository) {
    suspend operator fun invoke(preview: PlanImportPreview): AppResult<PlanImportResult> = repository.importPlan(preview)
}

class PlanTransferUseCases(
    val export: ExportPlanUseCase,
    val previewImport: PreviewPlanImportUseCase,
    val import: ImportPlanUseCase,
)
