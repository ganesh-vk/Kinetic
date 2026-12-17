package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
data class DeveloperPreferences(
    val debugModeEnabled: Boolean = false,
    val showLayoutBorders: Boolean = false,
    val logNetworkRequests: Boolean = false,
    val logDatabaseQueries: Boolean = false,
    val strictModeEnabled: Boolean = false,
    val showComposableInfo: Boolean = false,
    val enableExperimentalFeatures: Boolean = false,
    val crashReportingEnabled: Boolean = true,
    val analyticsEnabled: Boolean = true,
    val dataExportFormat: DataExportFormat = DataExportFormat.JSON,
)

@Serializable
enum class DataExportFormat {
    JSON,
    CSV,
    XML,
}
