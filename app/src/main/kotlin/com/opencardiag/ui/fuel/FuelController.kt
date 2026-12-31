package com.opencardiag.ui.fuel

import com.opencardiag.core.obd.ObdClient
import com.opencardiag.core.obd.ObdResult
import com.opencardiag.core.obd.elm.ElmResponse
import com.opencardiag.core.obd.fuel.FuelMethod
import com.opencardiag.core.obd.fuel.FuelReader
import com.opencardiag.core.obd.fuel.FuelSupport
import com.opencardiag.core.obd.fuel.FuelTrip
import com.opencardiag.core.obd.fuel.FuelUse
import com.opencardiag.core.obd.fuel.fuelSupport
import com.opencardiag.core.obd.transport.TransportClosedException
import com.opencardiag.data.CarFuelSettings
import com.opencardiag.data.FuelSettings
import com.opencardiag.data.HistoryCar
import com.opencardiag.data.SavedTrip
import com.opencardiag.ui.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class FuelUiState(
    /** Null until the car has told what it can report. */
    val support: FuelSupport? = null,
    val settings: CarFuelSettings = CarFuelSettings(),
    /** Null before the first answer. */
    val use: FuelUse? = null,
    /** The page is open and the car is asked again and again. */
    val isMeasuring: Boolean = false,
    /** The car didn't answer lately, so the momentary values in [use] are old. */
    val isWaiting: Boolean = true,
) {
    val method: FuelMethod? get() = (support as? FuelSupport.Available)?.method

    val needsEngineSize: Boolean get() = method?.needsEngineSize == true && settings.engineCc == null

    /** Nobody should type while driving. */
    val canEdit: Boolean get() = isWaiting || use?.isMoving != true

    val canCorrect: Boolean get() = canEdit && (use?.distanceKm ?: 0.0) >= FuelTrip.MIN_CORRECTION_KM

    /** Null when [realKmPerLitre] is too far off to be only a matter of accuracy. */
    fun correctionFor(realKmPerLitre: Double): Double? = use?.correctionFor(realKmPerLitre, settings.correction)

    companion object {
        /** Engine sizes accepted, in cc: from the smallest cars to the largest pickups. */
        val ENGINE_CC = 500..8000
    }
}

sealed interface FuelEvent {
    /** Sent by the page while it is visible; the car is asked only then. */
    data class SetActive(
        val active: Boolean,
    ) : FuelEvent

    data class SetEngineSize(
        val cc: Int,
    ) : FuelEvent

    /** Makes the average of this trip equal the consumption the user found out at the pump. */
    data class Correct(
        val realKmPerLitre: Double,
    ) : FuelEvent

    data object RemoveCorrection : FuelEvent

    data object ResetTrip : FuelEvent
}

/** What the fuel page needs from the screen that owns the connection. */
interface FuelHost {
    fun updateFuel(change: (FuelUiState) -> FuelUiState)

    /** The car stopped answering: closes the connection and says so. */
    suspend fun onLinkLost()

    /** Adds the trip to the history, or replaces its earlier state. */
    fun saveTrip(trip: SavedTrip)

    /** The trip was calculated with a wrong engine size. */
    fun discardTrip(startedAt: Long)
}

/** Measures fuel use on the connection owned by [host], while the fuel page is open. */
class FuelController(
    private val scope: CoroutineScope,
    private val store: FuelSettings,
    private val host: FuelHost,
    private val clock: () -> Long,
    private val wallClock: () -> Long,
) {
    private class Car(
        val obd: ObdClient,
        val id: String,
    ) {
        var support: FuelSupport? = null
        var settings = CarFuelSettings()
    }

    private var car: Car? = null
    private var isActive = false
    private var job: Job? = null

    /** Outlives a lost connection: the same car goes on where it stopped. */
    private val trip = FuelTrip()
    private var tripCar: HistoryCar? = null

    /** Wall-clock times of the trip's first and latest sample; null before the first. */
    private var tripTimes: LongRange? = null
    private var savedAt = 0L

    fun onEvent(event: FuelEvent) {
        when (event) {
            is FuelEvent.SetActive -> {
                setActive(event.active)
            }

            is FuelEvent.SetEngineSize -> {
                setEngineSize(event.cc)
            }

            is FuelEvent.Correct -> {
                correct(event.realKmPerLitre)
            }

            FuelEvent.RemoveCorrection -> {
                car?.let {
                    save(
                        it.settings.copy(correction = CarFuelSettings.NO_CORRECTION),
                    )
                }
            }

            FuelEvent.ResetTrip -> {
                saveTrip()
                resetTrip()
            }
        }
    }

    fun onConnected(
        obd: ObdClient,
        kind: HistoryCar,
    ) {
        if (kind.id != tripCar?.id) {
            trip.reset()
            tripTimes = null
        }
        tripCar = kind
        car = Car(obd, kind.id)
        start()
    }

    fun onDisconnected() {
        saveTrip()
        car = null
        job?.cancel()
        job = null
        host.updateFuel { FuelUiState() }
    }

    private fun setActive(active: Boolean) {
        isActive = active
        if (active) start() else pause()
    }

    private fun start() {
        val connected = car ?: return
        if (!isActive || job?.isActive == true) return
        job =
            scope.launch {
                try {
                    measure(connected)
                } catch (e: TransportClosedException) {
                    host.onLinkLost()
                }
            }
    }

    private fun pause() {
        saveTrip()
        job?.cancel()
        job = null
        host.updateFuel { it.copy(isMeasuring = false, isWaiting = true) }
    }

    private suspend fun measure(car: Car) {
        val support = car.support ?: prepare(car) ?: return
        host.updateFuel { it.copy(support = support, settings = car.settings) }
        val method = (support as? FuelSupport.Available)?.method ?: return
        val engineLitres = car.settings.engineCc?.let { it / CC_PER_LITRE }
        // The page asks for the size; entering it starts the measurement.
        if (method.needsEngineSize && engineLitres == null) return

        host.updateFuel { it.copy(isMeasuring = true) }
        val reader = FuelReader(car.obd, method, engineLitres, clock)
        while (true) {
            val sample = ask(reader::read) ?: return
            trip.add(sample, clock())
            val now = wallClock()
            tripTimes = (tripTimes?.first ?: now)..now
            // Often enough that little is lost when the app is closed in the middle of a drive.
            if (clock() - savedAt >= SAVE_INTERVAL_MS) saveTrip()
            host.updateFuel { it.copy(use = trip.use(car.settings.correction), isWaiting = false) }
            delay(MainViewModel.LIVE_CYCLE_PAUSE_MS)
        }
    }

    /** Once per connection: the settings of this kind of car, and what it can report. */
    private suspend fun prepare(car: Car): FuelSupport? {
        car.settings = store.load(car.id)
        return ask { car.obd.fuelSupport() }?.also { car.support = it }
    }

    /** Asks until the car answers. Null when it is gone; the connection is closed then. */
    private suspend fun <T : Any> ask(request: suspend () -> ObdResult<T>): T? {
        var timeouts = 0
        var misses = 0
        while (timeouts < MainViewModel.MAX_CONSECUTIVE_TIMEOUTS) {
            val answer = request()
            if (answer is ObdResult.Success) return answer.value
            if (answer is ObdResult.Failure && answer.response == ElmResponse.Timeout) timeouts++
            misses++
            if (misses == MAX_MISSES) host.updateFuel { it.copy(isWaiting = true) }
            delay(MainViewModel.LIVE_CYCLE_PAUSE_MS)
        }
        host.onLinkLost()
        return null
    }

    private fun setEngineSize(cc: Int) {
        val current = car?.settings ?: return
        if (cc !in FuelUiState.ENGINE_CC || cc == current.engineCc) return
        pause()
        // All fuel so far was calculated with the old size, and so was the correction.
        tripTimes?.let { host.discardTrip(it.first) }
        resetTrip()
        save(CarFuelSettings(engineCc = cc))
        start()
    }

    private fun correct(realKmPerLitre: Double) {
        val current = car?.settings ?: return
        val correction = trip.use(current.correction)?.correctionFor(realKmPerLitre, current.correction) ?: return
        save(current.copy(correction = correction))
    }

    private fun save(settings: CarFuelSettings) {
        val connected = car ?: return
        connected.settings = settings
        host.updateFuel { it.copy(settings = settings, use = trip.use(settings.correction)) }
        saveTrip()
        scope.launch { store.save(connected.id, settings) }
    }

    /** The current trip only: earlier ones keep the figures they were driven with. */
    private fun saveTrip() {
        savedAt = clock()
        // Until this page was opened the correction isn't loaded: saving would overwrite a good trip with a wrong one.
        val connected = car?.takeIf { it.support != null } ?: return
        val times = tripTimes ?: return
        val kind = tripCar ?: return
        // Without an average the trip is too short to mean anything.
        val use = trip.use(connected.settings.correction)?.takeIf { it.averageKmPerLitre != null } ?: return
        host.saveTrip(SavedTrip(kind, times.first, times.last, use.distanceKm, use.litres))
    }

    private fun resetTrip() {
        trip.reset()
        tripTimes = null
        host.updateFuel { it.copy(use = null, isWaiting = true) }
    }

    private companion object {
        const val CC_PER_LITRE = 1000.0
        const val MAX_MISSES = 3
        const val SAVE_INTERVAL_MS = 30_000L
    }
}
