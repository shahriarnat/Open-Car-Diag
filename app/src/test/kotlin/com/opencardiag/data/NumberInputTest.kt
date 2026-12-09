package com.opencardiag.data

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class NumberInputTest {
    @Test
    fun `reads numbers the way people type them`() {
        val cases =
            listOf(
                "1200000" to 1_200_000L,
                "1,200,000" to 1_200_000L,
                "۱٬۲۰۰٬۰۰۰" to 1_200_000L,
                "۱،۲۰۰،۰۰۰" to 1_200_000L,
                "١٢٣" to 123L,
                " 1 200 000 " to 1_200_000L,
                "1 200" to 1_200L,
                "0" to 0L,
                "" to null,
                "   " to null,
                "-5" to null,
                "12.5" to null,
                // German and Swiss grouping, as the cost field shows it in those languages.
                "1.850.000" to 1_850_000L,
                "35.000" to 35_000L,
                "1’200" to 1_200L,
                "1.20" to null,
                "1.2000" to null,
                "12a" to null,
                "99999999999999999999" to null,
            )
        cases.forEach { (text, expected) ->
            assertWithMessage("'$text'").that(NumberInput.parseLong(text)).isEqualTo(expected)
        }
        assertWithMessage("too big for Int").that(NumberInput.parseInt("3000000000")).isNull()
        assertWithMessage("Int").that(NumberInput.parseInt("۱۲۰٬۰۰۰")).isEqualTo(120_000)
    }
}
