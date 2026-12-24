package jp.usuiensan.taxijokemeter.data.location

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementStopPreferenceTest {
    @Test fun automaticStartRunsWhenUserHasNotStopped() {
        assertTrue(shouldStartMeasurement(stoppedByUser = false, explicitStart = false))
    }

    @Test fun automaticStartIsSuppressedAfterNotificationStop() {
        // Regression: 終了 on the location notification stopped the service,
        // but AppShell's ON_RESUME auto-resume restarted location updates
        // immediately, so Android kept showing location in use.
        assertFalse(shouldStartMeasurement(stoppedByUser = true, explicitStart = false))
    }

    @Test fun explicitStartOverridesNotificationStop() {
        // 出庫 / 実車 / 計測開始 are explicit starts and must restart.
        assertTrue(shouldStartMeasurement(stoppedByUser = true, explicitStart = true))
        assertTrue(shouldStartMeasurement(stoppedByUser = false, explicitStart = true))
    }
}
