package jp.usuiensan.taxijokemeter.data.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickupFeeToggleTest {
    @Test fun secondPressRemovesPickupFee() {
        val applied = togglePickupFeeSelection(applied = false, appliedAmountYen = 0, settingsAmountYen = 300)
        assertTrue(applied.applied)
        assertEquals(300L, applied.amountYen)
        assertEquals(300L, applied.chargesDeltaYen)

        val removed = togglePickupFeeSelection(applied = true, appliedAmountYen = applied.amountYen, settingsAmountYen = 300)
        assertFalse(removed.applied)
        assertEquals(0L, removed.amountYen)
        assertEquals(-300L, removed.chargesDeltaYen)
    }

    @Test fun removalSubtractsAppliedAmountEvenIfSettingsChanged() {
        val removed = togglePickupFeeSelection(applied = true, appliedAmountYen = 300, settingsAmountYen = 500)
        assertFalse(removed.applied)
        assertEquals(-300L, removed.chargesDeltaYen)
    }

    @Test fun zeroSettingsAmountDoesNotApply() {
        val result = togglePickupFeeSelection(applied = false, appliedAmountYen = 0, settingsAmountYen = 0)
        assertFalse(result.applied)
        assertEquals(0L, result.chargesDeltaYen)
    }
}
