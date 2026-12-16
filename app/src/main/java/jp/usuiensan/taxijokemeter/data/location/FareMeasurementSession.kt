package jp.usuiensan.taxijokemeter.data.location

import jp.usuiensan.taxijokemeter.domain.measurement.DrivingSample
import jp.usuiensan.taxijokemeter.domain.measurement.FareMeasurementMode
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

/** Leaving time fallback requires accuracy at or below this, sustained. */
internal const val RECOVERY_MAX_ACCURACY_METERS = 10.0

/**
 * Entering time fallback: accuracy above [ENTRY_IMMEDIATE_ACCURACY_METERS]
 * (or unknown / network-only, which arrives as POOR_ACCURACY without a
 * usable accuracy) enters immediately; accuracy in
 * ([ENTRY_DEGRADED_ACCURACY_METERS], [ENTRY_IMMEDIATE_ACCURACY_METERS]]
 * enters only after [ENTRY_DEGRADED_SUSTAINED_NANOS] sustained. Accuracy at
 * or below [ENTRY_DEGRADED_ACCURACY_METERS] is the premise for charging
 * distance. No continuable sample for [FARE_FALLBACK_TICK_THRESHOLD_NANOS]
 * also enters via the watchdog tick.
 */
internal const val ENTRY_DEGRADED_ACCURACY_METERS = 15.0
internal const val ENTRY_IMMEDIATE_ACCURACY_METERS = 30.0
internal const val ENTRY_DEGRADED_SUSTAINED_NANOS = 3_000_000_000L
/** A longer gap between degraded samples breaks the sustained run. */
internal const val ENTRY_DEGRADED_MAX_GAP_NANOS = 3_000_000_000L
internal const val RECOVERY_SUSTAINED_NANOS = 10_000_000_000L
/** A longer gap between good samples breaks the sustained run. */
internal const val RECOVERY_MAX_GAP_NANOS = 3_000_000_000L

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
    private var inTimeFallback = false
    private var goodAccuracySinceNanos: Long? = null
    private var lastGoodSampleNanos: Long? = null
    private var degradedSinceNanos: Long? = null
    private var lastDegradedSampleNanos: Long? = null
    /** A degraded pending interval is open (separate from the countdown,
     * which a STALE sample resets without discarding the interval). */
    private var degradedPending = false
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
        inTimeFallback = false
        goodAccuracySinceNanos = null
        lastGoodSampleNanos = null
        degradedSinceNanos = null
        lastDegradedSampleNanos = null
        degradedPending = false
        isActive = true
    }

    fun add(current: DrivingSample): MeasurementAccumulation? {
        if (!current.isFareContinuable) {
            // STALE / UNAVAILABLE breaks the sustained-good-accuracy run;
            // the watchdog tick charges the gap as time.
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            // Reset the sustained-entry countdown, but keep the pending
            // interval open so a following valid fix still discards it
            // (the watchdog tick settles it as time if no fix follows).
            degradedSinceNanos = null
            lastDegradedSampleNanos = null
            return null
        }
        if (occupancyState == null) occupancyState = current.occupancyState
        if (current.occupancyState != occupancyState) {
            occupancyState = current.occupancyState
            anchor = current
            if (current.isTimeFallback && !current.isDegradedAccuracy) inTimeFallback = true
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            degradedSinceNanos = null
            lastDegradedSampleNanos = null
            degradedPending = false
            return null
        }
        val previous = anchor
        // Ignore out-of-order / duplicate fixes (e.g. a late network fix):
        // letting them become the anchor would double-count fallback time.
        val previousElapsed = previous?.elapsedRealtimeNanos
        val currentElapsed = current.elapsedRealtimeNanos
        if (previousElapsed != null && currentElapsed != null && currentElapsed <= previousElapsed) return result
        if (current.isDegradedAccuracy && !inTimeFallback) {
            // Accuracy 15-30m: pending entry. Charge neither distance nor
            // time yet and keep the last good anchor, so that entering
            // fallback settles the whole pending interval as time, while
            // recovering first discards it (no jitter distance, no time).
            val nowNanos = sampleNanos(current)
            val lastDegraded = lastDegradedSampleNanos
            if (lastDegraded != null && nowNanos <= lastDegraded) return result
            if (degradedSinceNanos == null || lastDegraded == null || nowNanos - lastDegraded > ENTRY_DEGRADED_MAX_GAP_NANOS) {
                degradedSinceNanos = nowNanos
            }
            lastDegradedSampleNanos = nowNanos
            degradedPending = true
            if (previous == null) anchor = current.copy(measurementQuality = MeasurementQuality.POOR_ACCURACY)
            if (nowNanos - (degradedSinceNanos ?: nowNanos) < ENTRY_DEGRADED_SUSTAINED_NANOS) return result
            // Sustained 3s: enter fallback, settling from the anchor.
            inTimeFallback = true
            degradedSinceNanos = null
            lastDegradedSampleNanos = null
            degradedPending = false
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            val poorCopy = current.copy(measurementQuality = MeasurementQuality.POOR_ACCURACY)
            anchor = poorCopy
            val from = previous ?: return null
            val next = accumulator?.add(from, poorCopy, distanceOnly = occupancyState == OccupancyState.EMPTY) ?: return null
            result = next
            return next
        }
        if (current.isTimeFallback || current.accuracyMeters > ENTRY_IMMEDIATE_ACCURACY_METERS) {
            // Accuracy > 30m / unknown / network-only / watchdog tick, or
            // any POOR sample while already in fallback: immediate entry.
            // If a degraded-pending interval was open, the anchor is still
            // the last good sample, so the whole interval settles as time.
            inTimeFallback = true
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            degradedSinceNanos = null
            lastDegradedSampleNanos = null
            degradedPending = false
            val poorCurrent = current.copy(measurementQuality = MeasurementQuality.POOR_ACCURACY)
            anchor = poorCurrent
            if (previous == null) return null
            val next = accumulator?.add(previous, poorCurrent, distanceOnly = occupancyState == OccupancyState.EMPTY) ?: return null
            result = next
            return next
        }
        // VALID sample.
        if (!inTimeFallback) {
            if (degradedPending) {
                // Accuracy recovered before the degraded run reached 3s:
                // discard the pending interval and re-anchor here.
                val lastDegraded = lastDegradedSampleNanos
                if (lastDegraded != null && sampleNanos(current) <= lastDegraded) return result
                degradedSinceNanos = null
                lastDegradedSampleNanos = null
                degradedPending = false
                accumulator?.dropRetainedAnchor()
                anchor = current
                return result
            }
            anchor = current
            if (previous == null) return null
            // Synthetic POOR anchor from begin(): re-anchor only, no bridge.
            if (previous.isTimeFallback) return result
            val next = accumulator?.add(previous, current, distanceOnly = occupancyState == OccupancyState.EMPTY) ?: return null
            result = next
            return next
        }
        // In time fallback: distance mode resumes only after accuracy
        // <= 10m sustained for 10s. Until then segments are charged as
        // time by feeding the accumulator a POOR_ACCURACY copy, which
        // also keeps the distance anchor dropped (no double charge).
        val nowNanos = sampleNanos(current)
        val recovered = if (current.accuracyMeters <= RECOVERY_MAX_ACCURACY_METERS) {
            val since = goodAccuracySinceNanos
            val lastGood = lastGoodSampleNanos
            if (since == null || lastGood == null || nowNanos - lastGood > RECOVERY_MAX_GAP_NANOS) {
                goodAccuracySinceNanos = nowNanos
            }
            lastGoodSampleNanos = nowNanos
            nowNanos - (goodAccuracySinceNanos ?: nowNanos) >= RECOVERY_SUSTAINED_NANOS
        } else {
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            false
        }
        val poorCopy = current.copy(measurementQuality = MeasurementQuality.POOR_ACCURACY)
        anchor = if (recovered) current else poorCopy
        if (previous == null) return null
        val next = accumulator?.add(previous, poorCopy, distanceOnly = occupancyState == OccupancyState.EMPTY) ?: return null
        val adjusted = if (recovered) {
            inTimeFallback = false
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            next.copy(mode = FareMeasurementMode.DISTANCE)
        } else next
        result = adjusted
        return adjusted
    }

    private fun sampleNanos(sample: DrivingSample): Long =
        sample.elapsedRealtimeNanos ?: sample.timestamp.toEpochMilli() * 1_000_000L

    fun end(): MeasurementAccumulation? {
        if (!isActive) return null
        val completed = result
        accumulator = null
        anchor = null
        result = null
        occupancyState = null
        inTimeFallback = false
        goodAccuracySinceNanos = null
        lastGoodSampleNanos = null
        degradedSinceNanos = null
        lastDegradedSampleNanos = null
        degradedPending = false
        isActive = false
        return completed
    }

    fun setOccupancyState(next: OccupancyState) {
        if (occupancyState != next) {
            anchor = null
            goodAccuracySinceNanos = null
            lastGoodSampleNanos = null
            degradedSinceNanos = null
            lastDegradedSampleNanos = null
            degradedPending = false
        }
        occupancyState = next
    }

    fun currentResult(): MeasurementAccumulation? = result
}

/**
 * Accuracy in (15m, 30m]: degraded, but not bad enough to enter time
 * fallback immediately. POOR_ACCURACY at or below 15m means the sample was
 * forced poor without a usable accuracy (network-only / unknown), which
 * enters immediately like accuracy above 30m.
 */
private val DrivingSample.isDegradedAccuracy: Boolean
    get() = accuracyMeters > ENTRY_DEGRADED_ACCURACY_METERS &&
        accuracyMeters <= ENTRY_IMMEDIATE_ACCURACY_METERS &&
        (isValid || isTimeFallback)
