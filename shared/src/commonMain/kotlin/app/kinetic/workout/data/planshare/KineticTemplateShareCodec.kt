package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.planshare.KineticPlanShare
import app.kinetic.workout.domain.model.planshare.PlanShareDay
import app.kinetic.workout.domain.model.planshare.PlanShareExercise
import app.kinetic.workout.domain.model.planshare.PlanSharePlan
import app.kinetic.workout.domain.model.planshare.PlanShareTemplate
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val FORMAT = "kinetic-template"
private const val VERSION = 1
/** Version 2 adds superset groups; ungrouped templates stay version 1 for older readers. */
private const val SUPERSET_VERSION = 2

@Serializable
data class KineticTemplateShare(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val template: PlanShareTemplate,
    val exercises: List<PlanShareExercise>,
)

sealed interface TemplateShareDecodeResult {
    data class Success(val share: KineticTemplateShare) : TemplateShareDecodeResult
    data object Invalid : TemplateShareDecodeResult
}

/** A standalone envelope, validated using the same exercise/target rules as plan sharing. */
object KineticTemplateShareCodec {
    private val json = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = false }

    fun encode(template: WorkoutTemplate): String {
        val transferTemplate = template.toPlanShareTemplate()
        val share = KineticTemplateShare(
            version = if (transferTemplate.exercises.any { it.supersetGroup != null }) SUPERSET_VERSION else VERSION,
            template = transferTemplate,
            exercises = template.exercises.map { it.exercise }.distinctBy { it.id }.map { it.toPlanShareExercise() },
        )
        require(isValid(share)) { "Invalid template" }
        return json.encodeToString(share).also { require(it.encodeToByteArray().size <= MAX_PLAN_SHARE_BYTES) }
    }

    fun decode(contents: String): TemplateShareDecodeResult {
        if (contents.length > MAX_PLAN_SHARE_BYTES || contents.encodeToByteArray().size > MAX_PLAN_SHARE_BYTES) {
            return TemplateShareDecodeResult.Invalid
        }
        val share = runCatching {
            val element = json.parseToJsonElement(contents).jsonObject
            if (element["version"]?.jsonPrimitive?.intOrNull !in VERSION..SUPERSET_VERSION) return TemplateShareDecodeResult.Invalid
            json.decodeFromString<KineticTemplateShare>(contents)
        }.getOrNull() ?: return TemplateShareDecodeResult.Invalid
        return if (isValid(share)) TemplateShareDecodeResult.Success(share) else TemplateShareDecodeResult.Invalid
    }

    private fun isValid(share: KineticTemplateShare): Boolean {
        if (share.format != FORMAT || share.version !in VERSION..SUPERSET_VERSION) return false
        if (share.version == VERSION && share.template.exercises.any { it.supersetGroup != null }) return false
        val now = Clock.System.now()
        return KineticPlanShareValidator.isValid(
            KineticPlanShare(
                plan = PlanSharePlan(
                    id = "template-transfer", name = "Template transfer", createdAt = now, updatedAt = now,
                    days = listOf(PlanShareDay(1, templateId = share.template.id)),
                ),
                templates = listOf(share.template),
                exercises = share.exercises,
            ),
        )
    }
}
