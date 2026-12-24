package jp.usuiensan.taxijokemeter.data.meter

import jp.usuiensan.taxijokemeter.domain.meter.MeterState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationStopActionTest {
    @Test fun stopActionAvailableWhenNoFareIsBeingMeasured() {
        assertTrue(canStopMeasurementFromNotification(MeterState.EMPTY, fareActive = false))
        assertTrue(canStopMeasurementFromNotification(MeterState.PICKUP, fareActive = false))
        assertTrue(canStopMeasurementFromNotification(MeterState.REST, fareActive = false))
        assertTrue(canStopMeasurementFromNotification(MeterState.DEADHEAD, fareActive = false))
        assertTrue(canStopMeasurementFromNotification(MeterState.TOTAL, fareActive = false))
    }

    @Test fun stopActionHiddenWhileOccupiedOrPaying() {
        assertFalse(canStopMeasurementFromNotification(MeterState.OCCUPIED, fareActive = false))
        assertFalse(canStopMeasurementFromNotification(MeterState.PAYMENT, fareActive = false))
    }

    @Test fun stopActionHiddenWhileFareSessionIsActive() {
        MeterState.entries.forEach { state ->
            assertFalse("state=$state", canStopMeasurementFromNotification(state, fareActive = true))
        }
    }
}
