package com.opencardiag.data

import kotlinx.coroutines.flow.Flow

/**
 * The user's dashboard: tile order and which tiles show, by PID key.
 *
 * [order] may be partial or contain keys this car doesn't support; [arrange] fills in the rest in default order.
 * Most tiles show until the user hides them ([hidden]); the less common, optional ones only once switched on
 * ([extra]), or a modern car would fill the dashboard with sixty tiles and poll each one rarely.
 */
data class DashboardLayout(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val extra: Set<String> = emptySet(),
) {
    /** Every key in [available], in the user's order, with keys the user never moved in their default order. */
    fun arrange(available: List<String>): List<String> =
        order.filter { it in available }.distinct() + available.filterNot { it in order }

    fun isVisible(
        key: String,
        optional: Set<String> = emptySet(),
    ): Boolean = if (key in optional) key in extra else key !in hidden

    fun visible(
        available: List<String>,
        optional: Set<String> = emptySet(),
    ): List<String> = arrange(available).filter { isVisible(it, optional) }

    fun toggle(
        key: String,
        optional: Set<String> = emptySet(),
    ): DashboardLayout = if (key in optional) copy(extra = extra.toggled(key)) else copy(hidden = hidden.toggled(key))

    private fun Set<String>.toggled(key: String) = if (key in this) this - key else this + key

    /** Moves [key] one place towards the start ([up]) or end of the arranged [available] list. */
    fun move(
        key: String,
        up: Boolean,
        available: List<String>,
    ): DashboardLayout {
        val arranged = arrange(available).toMutableList()
        val from = arranged.indexOf(key)
        val to = if (up) from - 1 else from + 1
        if (from < 0 || to !in arranged.indices) return this
        arranged.add(to, arranged.removeAt(from))
        // Keep the remembered position of keys this car doesn't support, for the next car.
        return copy(order = arranged + order.filterNot { it in available })
    }
}

/** Persists the [DashboardLayout]. */
interface DashboardSettings {
    val layout: Flow<DashboardLayout>

    suspend fun save(layout: DashboardLayout)
}
