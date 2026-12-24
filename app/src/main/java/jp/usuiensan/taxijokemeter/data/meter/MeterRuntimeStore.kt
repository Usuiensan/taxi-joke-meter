package jp.usuiensan.taxijokemeter.data.meter

import jp.usuiensan.taxijokemeter.data.location.LocationHealth
import jp.usuiensan.taxijokemeter.domain.meter.DutyActivity
import jp.usuiensan.taxijokemeter.domain.meter.DutyLifecycle
import jp.usuiensan.taxijokemeter.domain.meter.MeterMenu
import jp.usuiensan.taxijokemeter.domain.meter.MeterRuntimeState
import jp.usuiensan.taxijokemeter.domain.meter.MeterState
import jp.usuiensan.taxijokemeter.domain.model.RoadMode
import jp.usuiensan.taxijokemeter.domain.model.FareAdjustmentType
import jp.usuiensan.taxijokemeter.domain.safety.SafetyEventType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class MeterRuntimeSnapshot(
    val dutyLifecycle: DutyLifecycle = DutyLifecycle.BEFORE_DEPARTURE,
    val meterState: MeterState = MeterState.EMPTY,
    val dutyActivity: DutyActivity = DutyActivity.WORKING,
    val roadMode: RoadMode = RoadMode.GENERAL,
    val fareYen: Long = 0,
    val meteredFareYen: Long = 0,
    val fareChargesYen: Long = 0,
    val tollChargesYen: Long = 0,
    val fareAdjustmentType: FareAdjustmentType = FareAdjustmentType.NONE,
    val fareAdjustmentPercent: Int = 0,
    val chargeableDistanceMeters: Long = 0,
    val actualDistanceMeters: Long = 0,
    val lowSpeedSeconds: Long = 0,
    val gpsHealth: LocationHealth = LocationHealth.UNAVAILABLE,
    val latestSpeedMps: Double? = null,
    val latestAccuracyMeters: Double? = null,
    val savedSampleCount: Int = 0,
    val menu: MeterMenu = MeterMenu.EMPTY_MENU,
    val dutySessionId: String? = null,
    val tripStartedAt: java.time.Instant? = null,
    val currentTripId: String? = null,
    val currentTripNumber: Int? = null,
    val chargeProgress: ChargeProgressUiState? = null,
    val pendingReservation: Boolean = false,
    val passengerCount: Int = 1,
    val waypointCount: Int = 0,
    val pickupFeeApplied: Boolean = false,
    val pickupFeeAmountYen: Long = 0,
    val restIntervalId: String? = null,
    val restStartedAt: java.time.Instant? = null,
    val restDistanceMeters: Long = 0,
    val safetyWarning: SafetyWarning? = null,
    val currentLocation: CurrentLocationDisplayState = CurrentLocationDisplayState(),
)

enum class CurrentLocationStatus { GPS_LOADING, GEOCODING, AVAILABLE, GEOCODE_UNAVAILABLE, GPS_UNAVAILABLE, STOPPED }

data class CurrentLocationDisplayState(
    val roadName: String? = null,
    val areaText: String? = null,
    val facilityName: String? = null,
    val status: CurrentLocationStatus = CurrentLocationStatus.GPS_LOADING,
)

internal fun fareNotificationText(fareYen: Long) = "¥%,d".format(Locale.US, fareYen)

/**
 * The location reminder notification carries a 終了 action so measurement
 * can be stopped without opening the app. It is hidden while a fare is
 * being measured (occupied / payment), and the service re-checks the same
 * condition when the action arrives so a stale notification cannot kill
 * an in-progress trip.
 */
internal fun canStopMeasurementFromNotification(meterState: MeterState, fareActive: Boolean): Boolean =
    !fareActive && meterState != MeterState.OCCUPIED && meterState != MeterState.PAYMENT

internal fun MeterRuntimeSnapshot.toMeterRuntimeState() = MeterRuntimeState(dutyLifecycle, meterState, dutyActivity, roadMode, menu)

data class SafetyWarning(
    val id: String,
    val meterState: MeterState,
    val shownAtElapsedRealtimeMillis: Long,
    val expiresAtElapsedRealtimeMillis: Long,
    val text: String,
) {
    fun isVisibleAt(nowElapsedRealtimeMillis: Long) = nowElapsedRealtimeMillis < expiresAtElapsedRealtimeMillis
}

fun safetyWarningText(type: SafetyEventType, accelerationMps2: Double?, speedKmh: Int?): String = when (type) {
    SafetyEventType.HARD_ACCELERATION -> "⚠ 急加速 (%.2fG)".format(kotlin.math.abs(accelerationMps2 ?: 0.0) / 9.80665)
    SafetyEventType.HARD_DECELERATION -> "⚠ 急減速 (%.2fG)".format(kotlin.math.abs(accelerationMps2 ?: 0.0) / 9.80665)
    SafetyEventType.OVERSPEED -> "⚠ 速度超過 (現在 ${speedKmh ?: 0} km/h)"
}

object MeterRuntimeStore {
    private val _snapshot = MutableStateFlow(MeterRuntimeSnapshot())
    val snapshot: StateFlow<MeterRuntimeSnapshot> = _snapshot.asStateFlow()
    private val warningScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    fun update(transform: (MeterRuntimeSnapshot) -> MeterRuntimeSnapshot) { _snapshot.update(transform) }
    fun resetMeter() { update { it.copy(fareYen = 0, meteredFareYen = 0, fareChargesYen = 0, tollChargesYen = 0, fareAdjustmentType = FareAdjustmentType.NONE, fareAdjustmentPercent = 0, actualDistanceMeters = 0, chargeableDistanceMeters = 0, lowSpeedSeconds = 0, chargeProgress = null, pendingReservation = false, passengerCount = 1, waypointCount = 0, pickupFeeApplied = false, pickupFeeAmountYen = 0, restIntervalId = null, restStartedAt = null, restDistanceMeters = 0) } }

    fun showSafetyWarning(text: String, nowElapsedRealtimeMillis: Long) {
        val warning = SafetyWarning(UUID.randomUUID().toString(), snapshot.value.meterState, nowElapsedRealtimeMillis, nowElapsedRealtimeMillis + 3_000L, text)
        update { it.copy(safetyWarning = warning) }
        warningScope.launch {
            delay(3_000L)
            update { if (it.safetyWarning?.id == warning.id) it.copy(safetyWarning = null) else it }
        }
    }
}

internal fun shouldRefreshCurrentLocation(
    lastGeocodedAtMillis: Long?, lastLatitude: Double?, lastLongitude: Double?,
    nowMillis: Long, latitude: Double, longitude: Double,
    lastAccuracyMeters: Double? = null, accuracyMeters: Double? = null,
): Boolean {
    if (lastGeocodedAtMillis == null || nowMillis - lastGeocodedAtMillis >= 60_000L) return true
    // 精度が号補完の条件（15m以内）へ入ったら、移動していなくても取り直す。
    if (nowMillis - lastGeocodedAtMillis >= 10_000L &&
        (lastAccuracyMeters == null || lastAccuracyMeters > 15.0) &&
        accuracyMeters != null && accuracyMeters <= 15.0) return true
    if (lastLatitude == null || lastLongitude == null) return false
    val earthRadiusMeters = 6_371_000.0
    val dLat = Math.toRadians(latitude - lastLatitude)
    val dLon = Math.toRadians(longitude - lastLongitude)
    val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lastLatitude)) * cos(Math.toRadians(latitude)) * sin(dLon / 2) * sin(dLon / 2)
    return earthRadiusMeters * 2 * atan2(sqrt(a), sqrt(1 - a)) >= 300.0
}
