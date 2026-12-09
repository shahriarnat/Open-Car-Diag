package com.opencardiag.ui.services

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DraftsTest {
    @Test
    fun `car form needs a name and, for a new car, the odometer`() {
        val ok = VehicleDraft("Pride", "۱۳۹۸", "۱٬۵۰۰", "۱۲۰٬۰۰۰", isNew = true, showErrors = true)
        assertThat(ok.valid).isTrue()
        assertThat(ok.yearValue).isEqualTo(1398)
        assertThat(ok.monthlyKm).isEqualTo(1_500)
        assertThat(ok.odometerKm).isEqualTo(120_000)

        val empty = VehicleDraft(" ", "", "1500", "", isNew = true, showErrors = true)
        assertThat(empty.valid).isFalse()
        assertThat(empty.nameError).isTrue()
        assertThat(empty.odometerError).isTrue()
        assertThat(empty.yearError).isFalse()

        val editing = VehicleDraft("Pride", "", "1500", "", isNew = false, showErrors = true)
        assertThat(editing.valid).isTrue()
    }

    @Test
    fun `errors only show after trying to save`() {
        val draft = VehicleDraft("", "x", "", "", isNew = true, showErrors = false)
        assertThat(draft.valid).isFalse()
        assertThat(listOf(draft.nameError, draft.yearError, draft.odometerError, draft.monthlyError)).containsExactly(
            false,
            false,
            false,
            false,
        )
    }

    @Test
    fun `record km and cost are optional but must be numbers`() {
        assertThat(RecordDraft("", "", "", hasPlan = true, showErrors = true).valid).isTrue()
        val typed = RecordDraft("۱۲۰٬۵۰۰", "1,850,000", "", hasPlan = true, showErrors = true)
        assertThat(typed.kmValue).isEqualTo(120_500)
        assertThat(typed.costValue).isEqualTo(1_850_000L)
        assertThat(RecordDraft("12k", "", "", hasPlan = true, showErrors = true).kmError).isTrue()
        assertThat(RecordDraft("", "", " ", hasPlan = false, showErrors = true).nameError).isTrue()
    }

    @Test
    fun `next km is optional, a number, and ahead of this service's odometer`() {
        val none = RecordDraft("120000", "", "", hasPlan = true, showErrors = true)
        assertThat(none.valid).isTrue()
        assertThat(none.nextKmValue).isNull()

        val ahead = RecordDraft("120000", "", "", hasPlan = true, showErrors = true, nextKm = "125,000")
        assertThat(ahead.valid).isTrue()
        assertThat(ahead.nextKmValue).isEqualTo(125_000)

        val behind = RecordDraft("120000", "", "", hasPlan = true, showErrors = true, nextKm = "120000")
        assertThat(behind.valid).isFalse()
        assertThat(behind.nextKmNotAheadError).isTrue()

        val text = RecordDraft("", "", "", hasPlan = true, showErrors = true, nextKm = "soon")
        assertThat(text.valid).isFalse()
        assertThat(text.nextKmError).isTrue()

        // Without this service's odometer there is nothing to compare with.
        assertThat(RecordDraft("", "", "", hasPlan = true, showErrors = true, nextKm = "5000").valid).isTrue()
    }

    @Test
    fun `plan intervals must be positive and a custom plan needs a name`() {
        assertThat(PlanDraft("5000", "", "", custom = false, showErrors = true).valid).isTrue()
        assertThat(PlanDraft("0", "", "", custom = false, showErrors = true).kmError).isTrue()
        assertThat(PlanDraft("", "-3", "", custom = false, showErrors = true).monthsError).isTrue()
        assertThat(PlanDraft("", "12", "", custom = true, showErrors = true).nameError).isTrue()
        assertThat(PlanDraft("", "", "Clutch", custom = true, showErrors = true).valid).isTrue()
    }
}
