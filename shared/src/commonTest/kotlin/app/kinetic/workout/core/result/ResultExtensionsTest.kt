package app.kinetic.workout.core.result

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class ResultExtensionsTest {

    @Test
    fun fold_maps_success_and_error_to_same_type() {
        val success: AppResult<String> = AppResult.Success("hello")
        val error: AppResult<String> = AppResult.Error(DomainError.UserError.NotFound)

        assertEquals("got: hello", success.fold({ "got: $it" }, { "err: $it" }))
        assertTrue(error.fold({ false }, { true }))
    }

    @Test
    fun map_transforms_success_value() {
        val success: AppResult<Int> = AppResult.Success(42)
        val error: AppResult<Int> = AppResult.Error(DomainError.ExerciseError.NotFound)

        val expected: AppResult<String> = AppResult.Success("42")
        assertEquals(expected, success.map { it.toString() })

        val expectedError: AppResult<String> = AppResult.Error(DomainError.ExerciseError.NotFound)
        assertEquals(expectedError, error.map { it.toString() })
    }

    @Test
    fun getOrThrow_returns_data_on_success() {
        val result: AppResult<String> = AppResult.Success("data")
        assertEquals("data", result.getOrThrow())
    }

    @Test
    fun getOrThrow_throws_on_error() {
        val result: AppResult<String> = AppResult.Error(DomainError.ExerciseError.AlreadyExists)
        assertFails { result.getOrThrow() }
    }

    @Test
    fun onSuccess_executes_side_effect_on_success() {
        var count = 0
        val result: AppResult<String> = AppResult.Success("data")
        val returned = result.onSuccess { count++ }
        assertEquals(1, count)
        assertEquals(result, returned)
    }

    @Test
    fun onSuccess_does_not_execute_side_effect_on_error() {
        var count = 0
        val result: AppResult<String> = AppResult.Error(DomainError.UserError.NotFound)
        result.onSuccess { count++ }
        assertEquals(0, count)
    }

    @Test
    fun onError_executes_side_effect_on_error() {
        var flag = false
        val result: AppResult<String> = AppResult.Error(DomainError.BodyweightError.InvalidWeight)
        val returned = result.onError { flag = true }
        assertTrue(flag)
        assertEquals(result, returned)
    }

    @Test
    fun onError_does_not_execute_side_effect_on_success() {
        var flag = false
        val result: AppResult<String> = AppResult.Success("ok")
        result.onError { flag = true }
        assertTrue(!flag)
    }
}
