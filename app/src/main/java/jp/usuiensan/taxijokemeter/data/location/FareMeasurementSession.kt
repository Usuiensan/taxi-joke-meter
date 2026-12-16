package jp.usuiensan.taxijokemeter.data.location

import jp.usuiensan.taxijokemeter.domain.measurement.DrivingSample
import jp.usuiensan.taxijokemeter.domain.measurement.MeasurementAccumulation
import jp.usuiensan.taxijokemeter.domain.measurement.MeasurementQuality
import jp.usuiensan.taxijokemeter.domain.measurement.OccupancyState
import jp.usuiensan.taxijokemeter.domain.measurement.SpeedSource
import jp.usuiensan.taxijokemeter.domain.measurement.TripMeasurementAccumulator
import jp.usuiensan.taxijokemeter.domain.model.FareRule
import jp.usuiensan.taxijokemeter.domain.model.RoadMode
import java.time.Instant

internal fun shouldAccumulateFare(occupancyState: OccupancyState): Boolean =
    occupancyState == OccupancyState.OCCUPIED || occupancyState == OccupancyState.EMPTY

/** No continuable (VALID / POOR_ACCURACY) sample for this long => time fare tick. */
internal const val FARE_FALLBACK_TICK_THRESHOLD_NANOS = 2_000_000_000L

/**
 * Whether the watchdog should feed a synthetic POOR_ACCURACY tick sample so
 * the fare keeps advancing on time while GPS is poor, stale, network-only,
 * or missing entirely. EMPTY never accumulates time.
 */
internal fun shouldTickFareFallback(
    nowElapsedRealtimeNanos: Long,
    lastContinuableElapsedRealtimeNanos: Long?,
    ticking: Boolean,
    occupancyState: OccupancyState,
    fareActive: Boolean,
    fareBeginElapsedRealtimeNanos: Long? = null,
): Boolean {
    if (!fareActive || occupancyState != OccupancyState.OCCUPIED) return false
    if (ticking) return true
    val reference = lastContinuableElapsedRealtimeNanos ?: fareBeginElapsedRealtimeNanos ?: return false
    return nowElapsedRealtimeNanos - reference >= FARE_FALLBACK_TICK_THRESHOLD_NANOS
}

class FareMeasurementSession(fareRule: FareRule) {
    private val fareRule = fareRule
    private var accumulator: TripMeasurementAccumulator? = null
    private var anchor: DrivingSample? = null
    private var result: MeasurementAccumulation? = null
    private var occupancyState: OccupancyState? = null
    var isActive: Boolean = false
        private set

    fun begin(
        initialOccupancyState: OccupancyState? = null,
        startElapsedRealtimeNanos: Long? = null,
        startTimestamp: Instant? = null,
    ) {
        if (isActive) return
        accumulator = TripMeasurementAccumulator(fareRule)
        // Anchor at the fare start as a POOR_ACCURACY sample so time fare
        // advances from the start even if the first fixes are poor/missing.
        // A following VALID sample only re-anchors (no distance bridge).
        anchor = if (startElapsedRealtimeNanos != null && startTimestamp != null) {
            DrivingSample(
                dutySessionId = "", timestamp = startTimestamp, latitude = 0.0, longitude = 0.0,
                accuracyMeters = Double.POSITIVE_INFINITY, speedMps = null, bearingDegrees = null,
                roadMode = RoadMode.GENERAL, occupancyState = initialOccupancyState ?: OccupancyState.OCCUPIED,
                measurementQuality = MeasurementQuality.POOR_ACCURACY,
                elapsedRealtimeNanos = startElapsedRealtimeNanos, speedSource = SpeedSource.UNAVAILABLE,
            )
        } else null
        result = null
        occupancyState = initialOccupancyState
        isActive = true
    }

    fun add(current: DrivingSample): MeasurementAccumulation? {
        if (!current.isFareContinuable) {
            return null
        }
        if (occupancyState == null) occupancyState = current.occupancyState
        if (current.occupancyState != occupancyState) {
            occupancyState = current.occupancyState
            anchor = current
            return null
        }
        val previous = anchor
        // Ignore out-of-order / duplicate fixes (e.g. a late network fix):
        // letting them become the anchor would double-count fallback time.
        val previousElapsed = previous?.elapsedRealtimeNanos
        val currentElapsed = current.elapsedRealtimeNanos
        if (previousElapsed != null && currentElapsed != null && currentElapsed <= previousElapsed) return result
        anchor = current
        if (previous == null) return null
        if (previous.isTimeFallback && current.isValid) return result
        val next = accumulator?.add(previous, current, distanceOnly = occupancyState == OccupancyState.EMPTY) ?: return null
        result = next
        return next
    }

    fun end(): MeasurementAccumulation? {
        if (!isActive) return null
        val completed = result
        accumulator = null
        anchor = null
        result = null
        occupancyState = null
        isActive = false
        return completed
    }

    fun setOccupancyState(next: OccupancyState) {
        if (occupancyState != next) anchor = null
        occupancyState = next
    }

    fun currentResult(): MeasurementAccumulation? = result
}
