package com.opencardiag.ui.lights

import androidx.annotation.DrawableRes
import com.opencardiag.R
import com.opencardiag.core.obd.obd.DtcUrgency
import com.opencardiag.ui.lights.LampColor.AMBER
import com.opencardiag.ui.lights.LampColor.BLUE
import com.opencardiag.ui.lights.LampColor.GREEN
import com.opencardiag.ui.lights.LampColor.RED
import com.opencardiag.ui.lights.LightDetail.CARS
import com.opencardiag.ui.lights.LightDetail.CAUSES
import com.opencardiag.ui.lights.LightDetail.FLASHING

enum class LampColor { RED, AMBER, GREEN, BLUE }

/** Texts that only some lights have. */
enum class LightDetail { CAUSES, FLASHING, CARS }

/** Where the meaning comes from; shown on every card. */
enum class LightSource { HANDBOOK, REPAIR_SITES }

/**
 * The lights of an instrument cluster, most urgent first; their words are in `res/values/lights.xml`. The sources and
 * the points on which they disagree are in features/05-dashboard-lights.md; change both together.
 *
 * [colors] has every color the light is known to have, the usual one first: it differs between cars. It is empty when
 * no source names one. [urgency] is null for a light that only tells that something is switched on or off.
 */
enum class WarningLight(
    @param:DrawableRes val icon: Int,
    val colors: Set<LampColor>,
    val urgency: DtcUrgency?,
    val details: Set<LightDetail> = emptySet(),
    val source: LightSource = LightSource.HANDBOOK,
) {
    OIL(R.drawable.light_oil, setOf(RED), DtcUrgency.STOP, setOf(CAUSES, FLASHING, CARS)),
    COOLANT(R.drawable.light_coolant, setOf(RED), DtcUrgency.STOP, setOf(CAUSES, CARS)),
    STOP(R.drawable.light_stop, setOf(RED), DtcUrgency.STOP, setOf(FLASHING, CARS)),
    BRAKE(R.drawable.light_brake, setOf(RED), DtcUrgency.STOP, setOf(CAUSES, CARS)),
    DOORS(R.drawable.light_doors, setOf(RED), DtcUrgency.STOP, setOf(CARS)),
    CHECK_ENGINE(R.drawable.light_engine, setOf(AMBER), DtcUrgency.SOON, setOf(CAUSES, FLASHING, CARS)),
    BATTERY(R.drawable.light_battery, setOf(RED), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    ABS(R.drawable.light_abs, setOf(AMBER), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    EBD(R.drawable.light_ebd, setOf(AMBER), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    AIRBAG(R.drawable.light_airbag, setOf(RED, AMBER), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    STEERING(R.drawable.light_steering, setOf(AMBER, RED), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    TYRES(R.drawable.light_tyres, setOf(AMBER), DtcUrgency.SOON, setOf(CAUSES, FLASHING, CARS)),
    GEARBOX(R.drawable.light_gearbox, setOf(AMBER, RED), DtcUrgency.SOON, setOf(CAUSES, CARS)),
    ESP(R.drawable.light_esp, setOf(AMBER), DtcUrgency.SOON, setOf(FLASHING, CARS)),
    SEAT_BELT(R.drawable.light_seat_belt, setOf(RED), DtcUrgency.SOON, setOf(CARS)),
    FUEL(R.drawable.ic_fuel, setOf(AMBER, RED), DtcUrgency.SOON, setOf(FLASHING, CARS)),
    IMMOBILISER(
        R.drawable.light_immobiliser,
        setOf(AMBER, RED),
        DtcUrgency.LATER,
        setOf(CAUSES, FLASHING),
        LightSource.REPAIR_SITES,
    ),
    SERVICE(R.drawable.ic_build, setOf(AMBER), DtcUrgency.LATER, setOf(CARS)),
    LAMP_FAULT(R.drawable.light_lamp_fault, setOf(AMBER), DtcUrgency.LATER, setOf(CAUSES, CARS)),
    AIRBAG_OFF(R.drawable.light_airbag_off, setOf(AMBER), null, setOf(FLASHING, CARS)),
    CRUISE(R.drawable.light_cruise, setOf(AMBER, GREEN), null, setOf(CARS)),
    REAR_FOG(R.drawable.light_rear_fog, setOf(AMBER), null),
    FRONT_FOG(R.drawable.light_front_fog, setOf(GREEN), null),
    LOW_BEAM(R.drawable.light_low_beam, setOf(GREEN), null),
    HIGH_BEAM(R.drawable.light_high_beam, setOf(BLUE), null),
    INDICATORS(R.drawable.light_indicators, setOf(GREEN), null, setOf(FLASHING, CARS)),
    WIPERS(R.drawable.light_wipers, emptySet(), null, setOf(CARS)),
    CNG(R.drawable.light_cng, setOf(GREEN), null, setOf(FLASHING)),
}
