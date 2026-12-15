package jp.usuiensan.taxijokemeter.data.meter

import jp.usuiensan.taxijokemeter.domain.meter.MeterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeterControllerPaymentTest {
    @Test
    fun emptyPaymentDoesNotRunFareEndOrDropoff() {
        assertFalse(shouldProcessPayment(MeterState.EMPTY))
    }

    @Test
    fun occupiedPaymentRunsFareEndAndDropoff() {
        assertTrue(shouldProcessPayment(MeterState.OCCUPIED))
    }

    @Test
    fun onlyPaymentCanFinalizeToTotal() {
        assertTrue(shouldFinalizePayment(MeterState.PAYMENT))
        assertFalse(shouldFinalizePayment(MeterState.OCCUPIED))
        assertFalse(shouldFinalizePayment(MeterState.EMPTY))
    }

    @Test
    fun reimbursementCanBeEnteredInOccupiedPaymentAndTotalModes() {
        assertTrue(canInputReimbursement(MeterState.OCCUPIED))
        assertTrue(canInputReimbursement(MeterState.PAYMENT))
        assertTrue(canInputReimbursement(MeterState.TOTAL))
        assertFalse(canInputReimbursement(MeterState.EMPTY))
        assertFalse(canInputReimbursement(MeterState.PICKUP))
        assertFalse(canInputReimbursement(MeterState.REST))
        assertFalse(canInputReimbursement(MeterState.DEADHEAD))
    }

    @Test
    fun reimbursementAmountIsClampedToValidRange() {
        assertEquals(0L, sanitizeReimbursementYen(-100L))
        assertEquals(0L, sanitizeReimbursementYen(0L))
        assertEquals(1_320L, sanitizeReimbursementYen(1_320L))
        assertEquals(MAX_REIMBURSEMENT_YEN, sanitizeReimbursementYen(MAX_REIMBURSEMENT_YEN + 500L))
    }
}
