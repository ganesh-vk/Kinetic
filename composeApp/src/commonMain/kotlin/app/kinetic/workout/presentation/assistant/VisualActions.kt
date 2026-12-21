package app.kinetic.workout.presentation.assistant

import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.assistant.visual.VisualAction
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.usecase.PlanUseCases
import app.kinetic.workout.domain.usecase.SessionUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases

/** Where a tapped visual button leads. */
sealed interface VisualActionResult {
    data class Send(val text: String) : VisualActionResult
    data class OpenTemplate(val id: String) : VisualActionResult
    data class OpenRoutine(val id: String) : VisualActionResult
    data object OpenActiveWorkout : VisualActionResult

    /** Nothing happened; [message] says why. */
    data class Refused(val message: String) : VisualActionResult
}

/** Runs visual buttons against current data, since the chat may be older than the templates it links to. */
class VisualActions(
    private val templates: TemplateUseCases,
    private val plans: PlanUseCases,
    private val sessions: SessionUseCases,
    private val writeCoordinator: UserDataWriteCoordinator,
) {
    suspend fun run(action: VisualAction): VisualActionResult = when (action) {
        is VisualAction.Send -> VisualActionResult.Send(action.text)
        is VisualAction.OpenTemplate ->
            if (templates.getById(action.id) is AppResult.Success) VisualActionResult.OpenTemplate(action.id) else TEMPLATE_GONE
        is VisualAction.OpenRoutine ->
            if (plans.getById(action.id) is AppResult.Success) VisualActionResult.OpenRoutine(action.id) else ROUTINE_GONE
        is VisualAction.StartTemplate -> start(action.id)
    }

    /** The same start as the Workout tab; storage refuses it while another workout is in progress. */
    private suspend fun start(templateId: String): VisualActionResult {
        val generation = writeCoordinator.currentGeneration()
        val template = (templates.getById(templateId) as? AppResult.Success)?.data
        // Data cleared since the tap took the template with it.
        if (template == null || !writeCoordinator.isCurrent(generation)) return TEMPLATE_GONE
        return when (val result = sessions.start(templateId = template.id, name = template.name)) {
            is AppResult.Success -> VisualActionResult.OpenActiveWorkout
            is AppResult.Error -> VisualActionResult.Refused(
                if (result.error == DomainError.SessionError.AlreadyActive) {
                    "Finish or discard the current workout first."
                } else {
                    "Could not start workout. Please try again."
                },
            )
        }
    }
}

private val TEMPLATE_GONE = VisualActionResult.Refused("This template no longer exists.")
private val ROUTINE_GONE = VisualActionResult.Refused("This routine no longer exists.")
