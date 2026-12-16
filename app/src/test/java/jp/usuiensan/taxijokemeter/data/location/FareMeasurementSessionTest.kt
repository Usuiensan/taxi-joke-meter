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

        assertEquals(0L, result!!.chargeableDistanceMeters)
        assertEquals(5L, result.lowSpeedSeconds)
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
        // Recovery: first VALID re-anchors, second adds only its own segment.
        session.add(sample(0.005, 13, occupancyState = OccupancyState.OCCUPIED))
        val result = session.add(sample(0.006, 14, occupancyState = OccupancyState.OCCUPIED))!!

        assertEquals(182L, result.chargeableDistanceMeters)
        assertEquals(10L, result.lowSpeedSeconds)
    }

    private fun sample(
        longitude: Double,
        second: Long,
        quality: MeasurementQuality = MeasurementQuality.VALID,
        speedMps: Double? = 10.0,
        occupancyState: OccupancyState = OccupancyState.EMPTY,
    ) = DrivingSample(
        dutySessionId = "duty-1", timestamp = Instant.ofEpochSecond(second), latitude = 35.0,
        longitude = longitude, accuracyMeters = 5.0, speedMps = speedMps, bearingDegrees = null,
        roadMode = RoadMode.GENERAL, occupancyState = occupancyState,
        measurementQuality = quality, elapsedRealtimeNanos = second * 1_000_000_000L,
        speedSource = SpeedSource.REPORTED,
    )
}
