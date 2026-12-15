package jp.usuiensan.taxijokemeter.ui.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfUpdateTest {
    @Test fun parsesRunNumberAsVersionCode() {
        assertEquals(42, parseReleaseVersionCode("v0.1.42"))
        assertEquals(7, parseReleaseVersionCode("v0.1.7"))
        assertNull(parseReleaseVersionCode("v0.1"))
        assertNull(parseReleaseVersionCode(""))
    }

    @Test fun newerOnlyWhenRunNumberGreater() {
        assertTrue(isNewerRelease("v0.1.43", 42))
        assertFalse(isNewerRelease("v0.1.42", 42))
        assertFalse(isNewerRelease("v0.1.41", 42))
        assertFalse(isNewerRelease("garbage", 1))
    }
}
