package app.kinetic.workout.domain.model

import kotlinx.datetime.Instant

data class HistoryFilter(
    val dateRange: ClosedRange<Instant>? = null,
    val templateId: String? = null,
    val status: SessionStatus? = null,
    val searchQuery: String? = null,
    val limit: Int? = null,
    val offset: Int = 0,
) {
    init {
        require(limit == null || limit > 0)
        require(offset >= 0)
    }
}
