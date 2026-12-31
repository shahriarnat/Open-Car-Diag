package com.opencardiag.ui.lights

import com.opencardiag.ui.ConnectionUi
import com.opencardiag.ui.MainUiState

/** What the car itself says about its check engine light. */
enum class MilReading { NOT_CONNECTED, UNREAD, OFF, ON }

/** "Not read" must never look like "off". */
val MainUiState.milReading: MilReading
    get() =
        when {
            connection !is ConnectionUi.Connected -> MilReading.NOT_CONNECTED
            !dtc.loaded -> MilReading.UNREAD
            dtc.milOn == null -> MilReading.UNREAD
            dtc.milOn -> MilReading.ON
            else -> MilReading.OFF
        }
