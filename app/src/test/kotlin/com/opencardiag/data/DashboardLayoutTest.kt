package com.opencardiag.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DashboardLayoutTest {
    private val available = listOf("rpm", "speed", "coolant", "voltage")

    @Test
    fun `default layout keeps the default order`() {
        assertThat(DashboardLayout().arrange(available)).isEqualTo(available)
    }

    @Test
    fun `saved order comes first, unknown keys are ignored, new keys follow in default order`() {
        val layout = DashboardLayout(order = listOf("voltage", "oil_temp", "rpm"))
        assertThat(layout.arrange(available)).containsExactly("voltage", "rpm", "speed", "coolant").inOrder()
    }

    @Test
    fun `hidden keys are arranged but not visible`() {
        val layout = DashboardLayout().toggle("speed")
        assertThat(layout.visible(available)).containsExactly("rpm", "coolant", "voltage").inOrder()
        assertThat(layout.toggle("speed").visible(available)).isEqualTo(available)
    }

    @Test
    fun `optional keys show only once switched on`() {
        val optional = setOf("coolant", "voltage")
        val layout = DashboardLayout()
        assertThat(layout.visible(available, optional)).containsExactly("rpm", "speed").inOrder()

        val on = layout.toggle("voltage", optional)
        assertThat(on.visible(available, optional)).containsExactly("rpm", "speed", "voltage").inOrder()
        assertThat(on.toggle("voltage", optional)).isEqualTo(layout)
    }

    @Test
    fun `move swaps with the neighbour and stops at the ends`() {
        val moved = DashboardLayout().move("coolant", up = true, available)
        assertThat(moved.arrange(available)).containsExactly("rpm", "coolant", "speed", "voltage").inOrder()
        assertThat(moved.move("rpm", up = true, available)).isEqualTo(moved)
        assertThat(moved.move("voltage", up = false, available)).isEqualTo(moved)
        assertThat(moved.move("missing", up = true, available)).isEqualTo(moved)
    }

    @Test
    fun `move remembers keys this car does not support`() {
        val layout = DashboardLayout(order = listOf("oil_temp", "speed"))
        val moved = layout.move("rpm", up = false, available)
        assertThat(moved.order).containsExactly("speed", "coolant", "rpm", "voltage", "oil_temp").inOrder()
    }
}
