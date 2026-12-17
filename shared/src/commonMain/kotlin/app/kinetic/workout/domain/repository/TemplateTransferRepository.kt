package app.kinetic.workout.domain.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.WorkoutTemplate

data class TemplateImportPreview(
    val name: String,
    val exerciseNames: List<String>,
    val importedName: String,
    val source: String,
)

interface TemplateTransferRepository {
    fun export(template: WorkoutTemplate): AppResult<String>
    suspend fun preview(contents: String): AppResult<TemplateImportPreview>
    suspend fun import(preview: TemplateImportPreview): AppResult<String>
}
