package app.kinetic.workout.assistant

import app.kinetic.workout.assistant.tools.AssistantTools
import app.kinetic.workout.assistant.tools.CalculatorTools
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.UserPreferences
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AssistantToolsTest {
    private class FakeUserRepository(unit: WeightUnit) : UserRepository {
        private val user = User(
            id = "user",
            username = null,
            displayName = "Sam",
            firstName = null,
            lastName = null,
            bio = null,
            profilePhotoUrl = null,
            birthDate = null,
            gender = null,
            experienceLevel = ExperienceLevel.INTERMEDIATE,
            bodyWeight = null,
            height = null,
            preferences = KineticPreferences(user = UserPreferences(weightUnit = unit)),
            createdAt = Instant.fromEpochMilliseconds(0),
            updatedAt = Instant.fromEpochMilliseconds(0),
            version = 1,
        )

        override fun observeUser(): Flow<User?> = flowOf(user)

        override suspend fun getUser(): AppResult<User> = AppResult.Success(user)

        override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)

        override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> = AppResult.Success(user)
    }

    private fun calculators(unit: WeightUnit): AssistantTools {
        val repository = FakeUserRepository(unit)
        val user = UserUseCases(GetUserUseCase(repository), ObserveUserUseCase(repository), SaveUserUseCase(repository), UpdatePreferencesUseCase(repository))
        return AssistantTools(CalculatorTools(user).tools())
    }

    private suspend fun AssistantTools.call(name: String, arguments: String): JsonObject =
        Json.parseToJsonElement(execute(ToolCall("c", name, arguments)) { true }).jsonObject

    @Test
    fun `plate math uses the user's bar and plates`() = runTest {
        val result = calculators(WeightUnit.KG).call("calculate_plates", """{"weight":100}""")

        assertEquals("kg", result.getValue("unit").jsonPrimitive.content)
        val plate = result.getValue("per_side").jsonArray.single().jsonObject
        assertEquals(20.0, plate.getValue("plate").jsonPrimitive.double)
        assertEquals(2, plate.getValue("count").jsonPrimitive.int)
        assertEquals(100.0, result.getValue("total").jsonPrimitive.double)
        assertTrue(result.getValue("exact").jsonPrimitive.boolean)
    }

    @Test
    fun `one-rep max accepts and returns the user's unit`() = runTest {
        val result = calculators(WeightUnit.LBS).call("estimate_one_rep_max", """{"weight":225,"reps":5}""")

        assertEquals("lb", result.getValue("unit").jsonPrimitive.content)
        assertTrue(abs(result.getValue("estimated_one_rep_max").jsonPrimitive.double - 262.5) < 0.01)
    }

    @Test
    fun `bad arguments return short errors`() = runTest {
        val tools = calculators(WeightUnit.KG)

        assertEquals("reps is required.", tools.call("estimate_one_rep_max", """{"weight":100}""").error())
        assertEquals("weight must be a number.", tools.call("calculate_plates", """{"weight":"heavy"}""").error())
        assertEquals("reps must be a whole number.", tools.call("estimate_one_rep_max", """{"weight":100,"reps":2.5}""").error())
        assertEquals("Arguments must be a JSON object.", tools.call("calculate_plates", "[1]").error())
    }

    private fun JsonObject.error(): String = getValue("error").jsonPrimitive.content
}
