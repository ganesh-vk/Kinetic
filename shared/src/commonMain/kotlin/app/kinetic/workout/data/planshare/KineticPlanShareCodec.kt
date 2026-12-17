package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.planshare.KINETIC_PLAN_SHARE_VERSION

import app.kinetic.workout.domain.model.planshare.KineticPlanShare

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val MAX_PLAN_SHARE_BYTES = 5 * 1024 * 1024

sealed interface KineticPlanShareDecodeResult {
    data class Success(val share: KineticPlanShare) : KineticPlanShareDecodeResult
    data object UnsupportedVersion : KineticPlanShareDecodeResult
    data object TooLarge : KineticPlanShareDecodeResult
    data class Invalid(val errors: List<PlanShareValidationError> = emptyList()) : KineticPlanShareDecodeResult
}

object KineticPlanShareCodec {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
        prettyPrint = false
    }

    fun encode(share: KineticPlanShare): String {
        require(KineticPlanShareValidator.isValid(share)) { "Invalid plan share" }
        val content = json.encodeToJsonElement(KineticPlanShare.serializer(), share)
        val encoded = if (share.version == 1) {
            val root = content.jsonObject
            val plan = root.getValue("plan").jsonObject
            json.encodeToString(JsonObject(root + ("plan" to JsonObject(plan - "periodicDeloadEveryWeeks"))))
        } else json.encodeToString(share)
        return encoded.also { encoded ->
            require(encoded.encodeToByteArray().size <= MAX_PLAN_SHARE_BYTES) { "Plan share is too large" }
        }
    }

    fun decode(contents: String): KineticPlanShareDecodeResult {
        if (contents.length > MAX_PLAN_SHARE_BYTES || contents.encodeToByteArray().size > MAX_PLAN_SHARE_BYTES) {
            return KineticPlanShareDecodeResult.TooLarge
        }
        val version = runCatching {
            json.parseToJsonElement(contents).jsonObject["version"]?.jsonPrimitive?.intOrNull
        }.getOrNull() ?: return KineticPlanShareDecodeResult.Invalid()
        if (version !in 1..KINETIC_PLAN_SHARE_VERSION) return KineticPlanShareDecodeResult.UnsupportedVersion
        val share = runCatching { json.decodeFromString<KineticPlanShare>(contents) }.getOrNull()
            ?: return KineticPlanShareDecodeResult.Invalid()
        val errors = KineticPlanShareValidator.validate(share)
        return if (errors.isEmpty()) KineticPlanShareDecodeResult.Success(share)
        else KineticPlanShareDecodeResult.Invalid(errors)
    }
}
