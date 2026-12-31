package com.opencardiag.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcSystem
import com.opencardiag.core.obd.obd.FuelType
import com.opencardiag.core.obd.obd.MonitorSubject
import com.opencardiag.core.obd.obd.ReadinessMonitor
import java.text.NumberFormat
import java.util.Locale

/** Name of a live value. [position] tells several sensors of one kind apart: `B1S2` is bank 1, sensor 2. */
data class PidLabel(
    @param:StringRes val text: Int,
    val position: String?,
) {
    fun resolve(name: String): String = if (position == null) name else "$name ${Labels.isolate(position)}"
}

@Composable
fun pidLabel(key: String): String = Labels.pid(key).let { it.resolve(stringResource(it.text)) }

fun Resources.pidLabel(key: String): String = Labels.pid(key).let { it.resolve(getString(it.text)) }

/** Maps core identifiers (PID keys, units, ECU profile ids, monitors) to string resources. */
object Labels {
    /** `lambda_b1s2`, `stft_b2`, `throttle_c`. */
    private val positioned = Regex("""^(.+)_(b\ds\d|b\d|[b-f])$""")

    /** The only bank on most cars, so naming it would just be noise. */
    private const val FIRST_BANK = "B1"

    fun pid(key: String): PidLabel {
        val match = positioned.matchEntire(key)
        val position = match?.groupValues?.get(2)?.uppercase(Locale.ROOT)
        val text = pidTexts[match?.groupValues?.get(1) ?: key] ?: R.string.value_unknown
        return PidLabel(text, position.takeUnless { it == FIRST_BANK })
    }

    /** By key without its position. */
    private val pidTexts: Map<String, Int> =
        mapOf(
            "engine_load" to R.string.pid_engine_load,
            "coolant_temp" to R.string.pid_coolant_temp,
            "stft" to R.string.pid_stft_b1,
            "ltft" to R.string.pid_ltft_b1,
            "fuel_pressure" to R.string.pid_fuel_pressure,
            "intake_map" to R.string.pid_intake_map,
            "engine_rpm" to R.string.pid_engine_rpm,
            "vehicle_speed" to R.string.pid_vehicle_speed,
            "timing_advance" to R.string.pid_timing_advance,
            "intake_air_temp" to R.string.pid_intake_air_temp,
            "maf" to R.string.pid_maf,
            "throttle" to R.string.pid_throttle,
            "o2" to R.string.pid_o2_b1s1,
            "run_time" to R.string.pid_run_time,
            "mil_distance" to R.string.pid_mil_distance,
            "fuel_rail_vacuum" to R.string.pid_fuel_rail,
            "fuel_rail_gauge" to R.string.pid_fuel_rail,
            "fuel_rail_absolute" to R.string.pid_fuel_rail,
            "lambda" to R.string.pid_lambda,
            "o2wide" to R.string.pid_o2_b1s1,
            "lambdawide" to R.string.pid_lambda,
            "o2current" to R.string.pid_o2_current,
            "egr_commanded" to R.string.pid_egr_commanded,
            "egr_error" to R.string.pid_egr_error,
            "evap_purge" to R.string.pid_evap_purge,
            "fuel_level" to R.string.pid_fuel_level,
            "warmups_since_clear" to R.string.pid_warmups_since_clear,
            "distance_since_clear" to R.string.pid_distance_since_clear,
            "evap_pressure" to R.string.pid_evap_pressure,
            "evap_absolute" to R.string.pid_evap_pressure,
            "evap_wide" to R.string.pid_evap_pressure,
            "barometric" to R.string.pid_barometric,
            "catalyst_temp" to R.string.pid_catalyst_temp,
            "module_voltage" to R.string.pid_module_voltage,
            "absolute_load" to R.string.pid_absolute_load,
            "lambda_commanded" to R.string.pid_lambda_commanded,
            "relative_throttle" to R.string.pid_relative_throttle,
            "ambient_temp" to R.string.pid_ambient_temp,
            "pedal" to R.string.pid_pedal,
            "throttle_commanded" to R.string.pid_throttle_commanded,
            "mil_time" to R.string.pid_mil_time,
            "time_since_clear" to R.string.pid_time_since_clear,
            "ethanol" to R.string.pid_ethanol,
            "stftrear" to R.string.pid_stftrear,
            "ltftrear" to R.string.pid_ltftrear,
            "relative_pedal" to R.string.pid_relative_pedal,
            "hybrid_battery" to R.string.pid_hybrid_battery,
            "oil_temp" to R.string.pid_oil_temp,
            "injection_timing" to R.string.pid_injection_timing,
            "fuel_rate" to R.string.pid_fuel_rate,
            "torque_demand" to R.string.pid_torque_demand,
            "torque_actual" to R.string.pid_torque_actual,
            "torque_reference" to R.string.pid_torque_reference,
            "torque_friction" to R.string.pid_torque_friction,
            "cylinder_fuel" to R.string.pid_cylinder_fuel,
            "odometer" to R.string.pid_odometer,
        )

    private val unitTexts: Map<String, Int> =
        mapOf(
            "rpm" to R.string.unit_rpm,
            "km/h" to R.string.unit_kmh,
            "°C" to R.string.unit_celsius,
            "%" to R.string.unit_percent,
            "kPa" to R.string.unit_kpa,
            "V" to R.string.unit_volt,
            "g/s" to R.string.unit_gs,
            "s" to R.string.unit_seconds,
            "°" to R.string.unit_degree,
            "λ" to R.string.unit_lambda,
            "mA" to R.string.unit_ma,
            "Pa" to R.string.unit_pa,
            "km" to R.string.unit_km,
            "min" to R.string.unit_min,
            "count" to R.string.unit_count,
            "L/h" to R.string.unit_lph,
            "Nm" to R.string.unit_nm,
            "mg" to R.string.unit_mg,
            "Ω" to R.string.unit_ohm,
        )

    @StringRes
    fun unit(unit: String): Int = unitTexts[unit] ?: R.string.value_unknown

    @StringRes
    fun ecuVehicles(profileId: String): Int =
        when (profileId) {
            "bosch_m797" -> R.string.ecu_vehicles_bosch_m797
            "siemens_c1x" -> R.string.ecu_vehicles_siemens_c1x
            "siemens_cr3" -> R.string.ecu_vehicles_siemens_cr3
            "bosch_me744" -> R.string.ecu_vehicles_bosch_me744
            "bosch_me749" -> R.string.ecu_vehicles_bosch_me749
            "bosch_me749_dena" -> R.string.ecu_vehicles_bosch_me749_dena
            "siemens_c1x_ef7" -> R.string.ecu_vehicles_siemens_c1x_ef7
            "sagem_s2000" -> R.string.ecu_vehicles_sagem_s2000
            "sagem_sl96" -> R.string.ecu_vehicles_sagem_sl96
            "bosch_me17" -> R.string.ecu_vehicles_bosch_me17
            "ezu" -> R.string.ecu_vehicles_ezu
            "valeo_j3x" -> R.string.ecu_vehicles_valeo_j3x
            else -> R.string.value_unknown
        }

    @StringRes
    fun dtcSystem(system: DtcSystem): Int =
        when (system) {
            DtcSystem.POWERTRAIN -> R.string.dtc_system_p
            DtcSystem.CHASSIS -> R.string.dtc_system_c
            DtcSystem.BODY -> R.string.dtc_system_b
            DtcSystem.NETWORK -> R.string.dtc_system_u
        }

    @StringRes
    fun monitor(monitor: ReadinessMonitor): Int =
        when (monitor) {
            ReadinessMonitor.MISFIRE -> R.string.monitor_misfire
            ReadinessMonitor.FUEL_SYSTEM -> R.string.monitor_fuel_system
            ReadinessMonitor.COMPONENTS -> R.string.monitor_components
            ReadinessMonitor.CATALYST -> R.string.monitor_catalyst
            ReadinessMonitor.HEATED_CATALYST -> R.string.monitor_heated_catalyst
            ReadinessMonitor.EVAPORATIVE_SYSTEM -> R.string.monitor_evaporative_system
            ReadinessMonitor.SECONDARY_AIR -> R.string.monitor_secondary_air
            ReadinessMonitor.AC_REFRIGERANT -> R.string.monitor_ac_refrigerant
            ReadinessMonitor.OXYGEN_SENSOR -> R.string.monitor_oxygen_sensor
            ReadinessMonitor.OXYGEN_SENSOR_HEATER -> R.string.monitor_oxygen_sensor_heater
            ReadinessMonitor.EGR_SYSTEM -> R.string.monitor_egr_system
            ReadinessMonitor.NMHC_CATALYST -> R.string.monitor_nmhc_catalyst
            ReadinessMonitor.NOX_SCR -> R.string.monitor_nox_scr
            ReadinessMonitor.BOOST_PRESSURE -> R.string.monitor_boost_pressure
            ReadinessMonitor.EXHAUST_GAS_SENSOR -> R.string.monitor_exhaust_gas_sensor
            ReadinessMonitor.PARTICULATE_FILTER -> R.string.monitor_particulate_filter
            ReadinessMonitor.EGR_VVT -> R.string.monitor_egr_vvt
        }

    @StringRes
    fun testSubject(subject: MonitorSubject): Int =
        when (subject) {
            MonitorSubject.OXYGEN_SENSOR -> R.string.monitor_oxygen_sensor
            MonitorSubject.CATALYST -> R.string.monitor_catalyst
            MonitorSubject.EGR -> R.string.monitor_egr_system
            MonitorSubject.VALVE_TIMING -> R.string.test_valve_timing
            MonitorSubject.EVAPORATIVE -> R.string.monitor_evaporative_system
            MonitorSubject.PURGE -> R.string.test_purge
            MonitorSubject.OXYGEN_SENSOR_HEATER -> R.string.monitor_oxygen_sensor_heater
            MonitorSubject.HEATED_CATALYST -> R.string.monitor_heated_catalyst
            MonitorSubject.SECONDARY_AIR -> R.string.monitor_secondary_air
            MonitorSubject.FUEL_SYSTEM -> R.string.monitor_fuel_system
            MonitorSubject.BOOST_PRESSURE -> R.string.monitor_boost_pressure
            MonitorSubject.NOX -> R.string.monitor_nox_scr
            MonitorSubject.MISFIRE -> R.string.monitor_misfire
            MonitorSubject.PARTICULATE_FILTER -> R.string.monitor_particulate_filter
            MonitorSubject.OTHER -> R.string.test_manufacturer
        }

    @StringRes
    fun fuel(type: FuelType): Int =
        when (type) {
            FuelType.PETROL -> R.string.fuel_petrol
            FuelType.DIESEL -> R.string.fuel_diesel
            FuelType.LPG -> R.string.fuel_lpg
            FuelType.CNG -> R.string.fuel_cng
            FuelType.ALCOHOL -> R.string.fuel_alcohol
            FuelType.ELECTRIC -> R.string.fuel_electric
            FuelType.BIFUEL -> R.string.fuel_bifuel
            FuelType.HYBRID -> R.string.fuel_hybrid
        }

    /** Display formatting in the user's locale (Persian digits on a Persian phone). Never use for OBD commands. */
    fun formatValue(
        value: Double,
        unit: String,
        locale: Locale,
    ): String {
        val digits =
            when (unit) {
                "λ", "mA" -> 2
                "V", "g/s", "°", "L/h", "mg" -> 1
                else -> 0
            }
        return formatNumber(value, digits, digits, locale)
    }

    /** Self-test results range from thousandths of a second to thousands of counts: shows up to three decimals. */
    fun formatTestValue(
        value: Double,
        locale: Locale,
    ): String = formatNumber(value, 0, MAX_TEST_DIGITS, locale)

    private const val MAX_TEST_DIGITS = 3

    /** Keeps [text] left-to-right, or an RTL layout draws "-3" as "3-" and "B1 A" as "A B1". */
    fun isolate(text: String): String = "$LTR_ISOLATE$text$POP_ISOLATE"

    const val LTR_ISOLATE = '\u2066'
    const val POP_ISOLATE = '\u2069'

    /** Parses `KEY|text` items such as those of `R.array.dtc_descriptions`. */
    fun parseKeyedItems(items: Array<String>): Map<String, String> =
        items
            .mapNotNull { item ->
                val parts = item.split('|', limit = 2)
                if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
            }.toMap()
}

/** In the user's locale, always drawn left-to-right. */
internal fun formatNumber(
    value: Double,
    minDigits: Int,
    maxDigits: Int,
    locale: Locale,
): String =
    Labels.isolate(
        NumberFormat
            .getNumberInstance(locale)
            .apply {
                minimumFractionDigits = minDigits
                maximumFractionDigits = maxDigits
            }.format(value),
    )
