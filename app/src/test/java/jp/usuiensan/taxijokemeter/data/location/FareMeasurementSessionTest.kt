package jp.usuiensan.taxijokemeter.data.location

import jp.usuiensan.taxijokemeter.domain.measurement.DrivingSample
import jp.usuiensan.taxijokemeter.domain.measurement.MeasurementQuality
import jp.usuiensan.taxijokemeter.domain.measurement.OccupancyState
import jp.usuiensan.taxijokemeter.domain.measurement.SpeedSource
import jp.usuiensan.taxijokemeter.domain.measurement.FareMeasurementMode
import jp.usuiensan.taxijokemeter.domain.model.FareRule
import jp.usuiensan.taxijokemeter.domain.model.RoadMode
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class FareMeasurementSessionTest {
    private val rule = FareRule(1_000, 500, 200, 100, 10, 75)

    @Test fun fareMeasurementIncludesOccupiedAndPaymentMeasurementStates() {
        assertEquals(true, shouldAccumulateFare(OccupancyState.OCCUPIED))
        assertEquals(true, shouldAccumulateFare(OccupancyState.EMPTY))
        assertEquals(false, shouldAccumulateFare(OccupancyState.REST))
    }

    @Test fun beginningTwiceDoesNotResetAnActiveFareMeasurement() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        val first = session.currentResult()

        session.begin(OccupancyState.OCCUPIED)

        assertEquals(first, session.currentResult())
    }

    @Test fun inactiveSessionDoesNotAccumulate() {
        val session = FareMeasurementSession(rule)

        assertEquals(null, session.add(sample(0.001, 1)))
    }

    @Test fun firstSampleAfterBeginIsAnchorAndOnlyFollowingSegmentAccumulates() {
        val session = FareMeasurementSession(rule)
        session.begin()

        session.add(sample(0.001, 1))
        session.add(sample(0.002, 2))

        assertEquals(91L, session.end()!!.chargeableDistanceMeters)
        assertEquals(null, session.add(sample(0.001, 3)))
    }

    @Test fun beginResetsAnchorFromPreviousMeasurement() {
        val session = FareMeasurementSession(rule)
        session.begin()
        session.add(sample(0.001, 1))
        session.end()

        session.begin()
        session.add(sample(0.003, 3))

        assertEquals(null, session.end())
    }

    @Test fun paymentLowSpeedAddsDistanceWithoutLowSpeedTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, speedMps = 1.0, occupancyState = OccupancyState.OCCUPIED))
        session.setOccupancyState(OccupancyState.EMPTY)

        session.add(sample(0.002, 2, speedMps = 1.0, occupancyState = OccupancyState.EMPTY))
        val result = session.add(sample(0.003, 3, speedMps = 1.0, occupancyState = OccupancyState.EMPTY))

        assertEquals(91L, result!!.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
    }

    @Test fun paymentStationaryAddsNeitherDistanceNorTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.EMPTY)
        session.add(sample(0.001, 1, speedMps = 0.0, occupancyState = OccupancyState.EMPTY))
        val result = session.add(sample(0.001, 2, speedMps = 0.0, occupancyState = OccupancyState.EMPTY))!!

        assertEquals(0L, result.actualDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
    }

    @Test fun paymentToOccupiedContinuesFromNewAnchorWithoutDistanceJump() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        session.setOccupancyState(OccupancyState.EMPTY)
        session.add(sample(0.003, 3, occupancyState = OccupancyState.EMPTY))
        session.setOccupancyState(OccupancyState.OCCUPIED)
        assertEquals(null, session.add(sample(0.004, 4, occupancyState = OccupancyState.OCCUPIED)))
        val result = session.add(sample(0.005, 5, occupancyState = OccupancyState.OCCUPIED))!!

        assertEquals(91L, result.actualDistanceMeters)
        assertEquals(91L, result.chargeableDistanceMeters)
    }

    @Test fun changingOccupancyCutsTheSegmentAnchor() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.setOccupancyState(OccupancyState.EMPTY)

        assertEquals(null, session.add(sample(0.002, 2, occupancyState = OccupancyState.EMPTY)))
    }

    @Test fun resumingOccupancyCutsThePaymentAnchor() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.setOccupancyState(OccupancyState.EMPTY)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.EMPTY))
        session.setOccupancyState(OccupancyState.OCCUPIED)

        assertEquals(null, session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED)))
    }

    @Test fun invalidSampleDoesNotBecomeFareAnchor() {
        val session = FareMeasurementSession(rule)
        session.begin()

        session.add(sample(0.001, 1, MeasurementQuality.STALE))
        assertEquals(null, session.add(sample(0.002, 2)))

        assertEquals(null, session.end())
    }

    @Test fun shortInvalidGapCanRecoverDistanceWithoutLowSpeedTime() {
        MeasurementQuality.entries.filter { it != MeasurementQuality.VALID && it != MeasurementQuality.POOR_ACCURACY }.forEach { quality ->
            val session = FareMeasurementSession(rule)
            session.begin()
            session.add(sample(0.001, 1))
            session.add(sample(0.0015, 2, quality))
            session.add(sample(0.002, 3))
            session.add(sample(0.003, 4))

            assertEquals(182L, session.end()!!.chargeableDistanceMeters)
        }
    }

    @Test fun poorAccuracyDoesNotAdvanceLowSpeedTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))

        val result = session.add(sample(0.002, 6, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))

        assertEquals(5L, result!!.lowSpeedSeconds)
    }

    @Test fun returningToValidAfterPoorAccuracyDoesNotBridgeDistance() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 6, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))

        val result = session.add(sample(0.003, 7, occupancyState = OccupancyState.OCCUPIED))

        // One good sample is not enough to leave time fallback: the segment
        // is still charged as time and no distance is bridged.
        assertEquals(0L, result!!.chargeableDistanceMeters)
        assertEquals(6L, result.lowSpeedSeconds)
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
    }

    @Test fun poorAccuracyFromFareBeginAdvancesLowSpeedTime() {
        // Regression: GPS poor from the very start of the trip (or no fix at
        // all, driven by synthetic tick samples) must advance time fare.
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED, startElapsedRealtimeNanos = 1_000_000_000L, startTimestamp = Instant.ofEpochSecond(1))

        val result = session.add(sample(0.001, 11, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))

        assertEquals(10L, result!!.lowSpeedSeconds)
        assertEquals(0L, result.chargeableDistanceMeters)
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
    }

    @Test fun outOfOrderSampleDoesNotDoubleCountFallbackTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.001, 11, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        // Late network fix with an older monotonic time must be ignored.
        session.add(sample(0.001, 6, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        val result = session.add(sample(0.001, 16, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))

        assertEquals(15L, result!!.lowSpeedSeconds)
    }

    @Test fun staleGapThenTickSampleRecoversElapsedTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        // STALE samples are dropped; the watchdog tick (POOR sample with the
        // current monotonic time) must recover the whole gap as time fare.
        session.add(sample(0.001, 5, MeasurementQuality.STALE, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        val result = session.add(sample(0.001, 21, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))

        assertEquals(20L, result!!.lowSpeedSeconds)
    }

    @Test fun fareFallbackTickPolicy() {
        val t0 = 1_000_000_000L
        // Fresh continuable sample: no tick.
        assertEquals(false, shouldTickFareFallback(t0 + 1_000_000_000L, t0, ticking = false, occupancyState = OccupancyState.OCCUPIED, fareActive = true))
        // Continuable sample older than the threshold: tick.
        assertEquals(true, shouldTickFareFallback(t0 + 3_000_000_000L, t0, ticking = false, occupancyState = OccupancyState.OCCUPIED, fareActive = true))
        // Once ticking, keep ticking every watchdog cycle.
        assertEquals(true, shouldTickFareFallback(t0 + 500_000_000L, t0, ticking = true, occupancyState = OccupancyState.OCCUPIED, fareActive = true))
        // EMPTY never accumulates time; inactive fare never ticks.
        assertEquals(false, shouldTickFareFallback(t0 + 60_000_000_000L, t0, ticking = true, occupancyState = OccupancyState.EMPTY, fareActive = true))
        assertEquals(false, shouldTickFareFallback(t0 + 60_000_000_000L, t0, ticking = true, occupancyState = OccupancyState.OCCUPIED, fareActive = false))
        // No continuable sample yet: tick once the fare has been running.
        assertEquals(true, shouldTickFareFallback(t0 + 3_000_000_000L, null, ticking = false, occupancyState = OccupancyState.OCCUPIED, fareActive = true, fareBeginElapsedRealtimeNanos = t0))
    }

    @Test fun recoveryAfterFallbackTicksDoesNotChargeDistanceAcrossOutage() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        // Outage: synthetic POOR ticks charge time only.
        session.add(sample(0.002, 7, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 12, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        // Recovery needs accuracy <= 5m sustained for 10s; until then time
        // keeps accumulating and distance does not move.
        var result = session.add(sample(0.005, 13, occupancyState = OccupancyState.OCCUPIED))!!
        for (second in 14L..23L) {
            result = session.add(sample(0.005 + (second - 13) * 0.001, second, occupancyState = OccupancyState.OCCUPIED))!!
        }
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
        result = session.add(sample(0.016, 24, occupancyState = OccupancyState.OCCUPIED))!!

        assertEquals(182L, result.chargeableDistanceMeters)
        assertEquals(21L, result.lowSpeedSeconds)
    }


    @Test fun recoveryRequiresGoodAccuracyForTenSeconds() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        // Accuracy 5m from t=3: at t=12 only 9s sustained, still fallback.
        var result = session.add(sample(0.003, 3, occupancyState = OccupancyState.OCCUPIED))!!
        for (second in 4L..12L) {
            result = session.add(sample(0.003 + (second - 3) * 0.001, second, occupancyState = OccupancyState.OCCUPIED))!!
        }
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        assertEquals(0L, result.chargeableDistanceMeters)
        assertEquals(11L, result.lowSpeedSeconds)
        // t=13 reaches 10s sustained: back to distance mode, time charged
        // up to recovery, no distance bridged across the fallback.
        result = session.add(sample(0.013, 13, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
        assertEquals(0L, result.chargeableDistanceMeters)
        assertEquals(12L, result.lowSpeedSeconds)
        // Following segment charges distance again.
        result = session.add(sample(0.014, 14, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(12L, result.lowSpeedSeconds)
    }

    @Test fun accuracyAboveTenMetersResetsRecoveryCountdown() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        for (second in 3L..11L) {
            session.add(sample(0.003, second, occupancyState = OccupancyState.OCCUPIED))
        }
        // 12m accuracy (still VALID) at t=12 resets the countdown.
        var result = session.add(sample(0.003, 12, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 12.0))!!
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        for (second in 13L..22L) {
            result = session.add(sample(0.003, second, occupancyState = OccupancyState.OCCUPIED))!!
        }
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        result = session.add(sample(0.003, 23, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
        assertEquals(22L, result.lowSpeedSeconds)
        assertEquals(0L, result.chargeableDistanceMeters)
    }

    @Test fun poorSampleDuringCountdownResetsRecovery() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED, startElapsedRealtimeNanos = 1_000_000_000L, startTimestamp = Instant.ofEpochSecond(1))
        session.add(sample(0.001, 2, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        for (second in 3L..11L) {
            session.add(sample(0.003, second, occupancyState = OccupancyState.OCCUPIED))
        }
        session.add(sample(0.003, 12, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        var result = session.add(sample(0.003, 13, occupancyState = OccupancyState.OCCUPIED))!!
        for (second in 14L..22L) {
            result = session.add(sample(0.003, second, occupancyState = OccupancyState.OCCUPIED))!!
        }
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        result = session.add(sample(0.003, 23, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
    }

    @Test fun accuracyAboveThirtyMetersEntersTimeFallbackImmediately() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        val result = session.add(sample(0.002, 6, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 31.0))!!
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        assertEquals(5L, result.lowSpeedSeconds)
        assertEquals(0L, result.chargeableDistanceMeters)
    }

    @Test fun degradedAccuracyEntersTimeFallbackOnlyAfterThreeSecondsSustained() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        // Accuracy 20m from t=3: at t=5 only 2s sustained, not yet fallback.
        // The pending interval charges neither distance nor time yet.
        var result = session.add(sample(0.003, 3, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))!!
        result = session.add(sample(0.004, 4, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))!!
        result = session.add(sample(0.005, 5, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))!!
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
        // t=6 reaches 3s sustained: enters fallback and the whole pending
        // interval (from the last good anchor at t=2) is charged as time.
        result = session.add(sample(0.006, 6, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))!!
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(4L, result.lowSpeedSeconds)
    }

    @Test fun singleDegradedSampleDoesNotEnterFallbackAndPendingDistanceIsDiscarded() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.003, 3, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        // Accuracy recovers before 3s: no fallback, pending interval is
        // discarded (neither its jitter distance nor time is charged).
        var result = session.add(sample(0.005, 4, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
        result = session.add(sample(0.006, 5, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(182L, result.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
    }

    @Test fun staleDuringPendingStillDiscardsIntervalOnRecovery() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.003, 3, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        session.add(sample(0.003, 3, MeasurementQuality.STALE, speedMps = null, occupancyState = OccupancyState.OCCUPIED))
        // Valid fix before the watchdog tick: pending interval (t=2-4)
        // must still be discarded, not billed as distance or time.
        var result = session.add(sample(0.005, 4, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
        result = session.add(sample(0.006, 5, occupancyState = OccupancyState.OCCUPIED))!!
        assertEquals(182L, result.chargeableDistanceMeters)
        assertEquals(0L, result.lowSpeedSeconds)
    }

    @Test fun immediatePoorDuringPendingChargesWholePendingIntervalAsTime() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.003, 3, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        val result = session.add(sample(0.004, 5, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 40.0))!!
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        assertEquals(91L, result.chargeableDistanceMeters)
        assertEquals(3L, result.lowSpeedSeconds)
    }

    @Test fun degradedAccuracyFromFareBeginEntersFallbackAfterThreeSeconds() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED, startElapsedRealtimeNanos = 1_000_000_000L, startTimestamp = Instant.ofEpochSecond(1))
        var result = session.add(sample(0.001, 2, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        assertEquals(null, result)
        session.add(sample(0.002, 3, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        session.add(sample(0.003, 4, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))
        result = session.add(sample(0.004, 5, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 20.0))!!
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        assertEquals(4L, result.lowSpeedSeconds)
        assertEquals(0L, result.chargeableDistanceMeters)
    }

    @Test fun recoveryWithTenMeterAccuracySustainedTenSeconds() {
        val session = FareMeasurementSession(rule)
        session.begin(OccupancyState.OCCUPIED)
        session.add(sample(0.001, 1, occupancyState = OccupancyState.OCCUPIED))
        session.add(sample(0.002, 2, MeasurementQuality.POOR_ACCURACY, speedMps = null, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 40.0))
        // Accuracy exactly 10m from t=3 counts toward recovery.
        var result = session.add(sample(0.003, 3, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 10.0))!!
        for (second in 4L..12L) {
            result = session.add(sample(0.003, second, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 10.0))!!
        }
        assertEquals(FareMeasurementMode.TIME_FALLBACK, result.mode)
        result = session.add(sample(0.003, 13, occupancyState = OccupancyState.OCCUPIED, accuracyMeters = 10.0))!!
        assertEquals(FareMeasurementMode.DISTANCE, result.mode)
        assertEquals(12L, result.lowSpeedSeconds)
        assertEquals(0L, result.chargeableDistanceMeters)
    }

    private fun sample(
        longitude: Double,
        second: Long,
        quality: MeasurementQuality = MeasurementQuality.VALID,
        speedMps: Double? = 10.0,
        occupancyState: OccupancyState = OccupancyState.EMPTY,
        accuracyMeters: Double = 5.0,
    ) = DrivingSample(
        dutySessionId = "duty-1", timestamp = Instant.ofEpochSecond(second), latitude = 35.0,
        longitude = longitude, accuracyMeters = accuracyMeters, speedMps = speedMps, bearingDegrees = null,
        roadMode = RoadMode.GENERAL, occupancyState = occupancyState,
        measurementQuality = quality, elapsedRealtimeNanos = second * 1_000_000_000L,
        speedSource = SpeedSource.REPORTED,
    )
}
