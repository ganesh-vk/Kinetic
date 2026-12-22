package app.kinetic.workout.assistant.tools

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.assistant.ApprovalKind
import app.kinetic.workout.assistant.ApprovalSection
import app.kinetic.workout.assistant.RoutinePreview
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError

/** A validated write: the card to show, the state it was [basedOn], and how to save it at a data generation. */
internal class PreparedWrite(
    val title: String,
    val summary: String,
    val preview: List<ApprovalSection>,
    val kind: ApprovalKind = ApprovalKind.Normal,
    val basedOn: Any? = null,
    val routine: RoutinePreview? = null,
    val commit: suspend (generation: Long) -> String,
) {
    fun matches(other: PreparedWrite): Boolean =
        title == other.title && summary == other.summary && preview == other.preview && routine == other.routine &&
            basedOn == other.basedOn
}

/**
 * Asks for approval of what [prepare] returns, then prepares again before saving. Nothing is written when app data was
 * cleared, or when the item changed or vanished, after the card was shown.
 */
internal suspend fun approvedWrite(coordinator: UserDataWriteCoordinator, prepare: suspend () -> PreparedWrite): ToolAction {
    val generation = coordinator.currentGeneration()
    val shown = prepare()
    return ToolAction.NeedsApproval(shown.summary, shown.title, shown.kind, shown.preview, shown.routine) {
        if (!coordinator.isCurrent(generation)) return@NeedsApproval toolError("App data was cleared; nothing was saved.")
        val current = try {
            prepare()
        } catch (expected: ToolArgumentException) {
            return@NeedsApproval toolError("This changed after the card was shown; nothing was saved. ${expected.message}")
        }
        if (current.matches(shown)) {
            current.commit(generation)
        } else {
            toolError("This changed after the card was shown; nothing was saved. Read it again before proposing a new change.")
        }
    }
}

internal inline fun <T> AppResult<T>.toToolResult(action: String, success: (T) -> String): String = when (this) {
    is AppResult.Success -> success(data)
    is AppResult.Error -> when (error) {
        DomainError.PlanError.VersionConflict -> toolError("The routine changed in the meantime; nothing was saved. Read it again first.")
        else -> toolError("Could not $action (${error::class.simpleName}); nothing was saved.")
    }
}
