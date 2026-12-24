package jp.usuiensan.taxijokemeter.data.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JushoGoResolverTest {
    @Test
    fun parsesNearestAndSecond() {
        val body = """
            {"found":true,"available":true,
             "nearest":{"address":"神奈川県横浜市西区高島二丁目14番2号",
               "municipality":"神奈川県横浜市西区","town":"高島二丁目",
               "ban":"14","go":"2","distanceMeters":16.8},
             "second":{"address":"神奈川県横浜市西区高島二丁目14番1号",
               "municipality":"神奈川県横浜市西区","town":"高島二丁目",
               "ban":"14","go":"1","distanceMeters":22.1}}
        """.trimIndent()
        val result = parseJushoResponse(body)
        assertEquals("2", result?.nearest?.go)
        assertEquals("14", result?.nearest?.ban)
        assertEquals(16.8, result?.nearest?.distanceMeters ?: -1.0, 0.001)
        assertEquals("1", result?.second?.go)
    }

    @Test
    fun noDataReturnsNull() {
        assertNull(parseJushoResponse("""{"found":false,"available":true,"nearest":null,"second":null}"""))
        assertNull(parseJushoResponse("""{"found":true,"nearest":{"ban":"14","distanceMeters":3.0}}"""))
    }
}
