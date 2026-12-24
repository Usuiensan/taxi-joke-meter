package jp.usuiensan.taxijokemeter.domain.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JushoGoPolicyTest {
    private fun candidate(distance: Double, ban: String = "14", go: String = "2") =
        JushoCandidate(
            address = "神奈川県横浜市西区高島二丁目${ban}番${go}号",
            municipality = "神奈川県横浜市西区",
            town = "高島二丁目",
            ban = ban,
            go = go,
            distanceMeters = distance,
        )

    private fun base() = ReverseGeocodeResult(
        canonicalAddress = "神奈川県横浜市西区高島2丁目14番",
        reportAddress = "横浜市西区高島2丁目14番",
        landmarkName = null,
        landmarkDetail = null,
        areaText = "横浜市西区高島2丁目",
        municipality = "横浜市西区",
        town = "高島",
        chome = "2丁目",
        block = "14",
    )

    @Test
    fun corroboratedAdoptionBoundaries() {
        // 横浜駅東口の実測形: 最寄り16.8m、次点22.1m（差5.3m）。
        assertTrue(shouldAdoptJushoGo(15.0, candidate(16.8), candidate(22.1, go = "1"), true))
        assertTrue(shouldAdoptJushoGo(8.0, candidate(25.0), candidate(28.0, go = "1"), true))
        assertFalse(shouldAdoptJushoGo(15.1, candidate(16.8), candidate(22.1, go = "1"), true))
        assertFalse(shouldAdoptJushoGo(null, candidate(16.8), candidate(22.1, go = "1"), true))
        assertFalse(shouldAdoptJushoGo(8.0, candidate(25.1), candidate(40.0, go = "1"), true))
        // 次点が近すぎる（曖昧）場合は付けない。
        assertFalse(shouldAdoptJushoGo(8.0, candidate(10.0), candidate(12.9, go = "1"), true))
        assertTrue(shouldAdoptJushoGo(8.0, candidate(10.0), null, true))
        assertFalse(shouldAdoptJushoGo(8.0, null, null, true))
    }

    @Test
    fun uncorroboratedAdoptionIsStricter() {
        assertTrue(shouldAdoptJushoGo(10.0, candidate(15.0), candidate(23.0, go = "1"), false))
        assertFalse(shouldAdoptJushoGo(10.1, candidate(15.0), candidate(23.0, go = "1"), false))
        assertFalse(shouldAdoptJushoGo(8.0, candidate(15.1), candidate(30.0, go = "1"), false))
        assertFalse(shouldAdoptJushoGo(8.0, candidate(10.0), candidate(17.9, go = "1"), false))
    }

    @Test
    fun corroborationNormalizesChomeNumerals() {
        assertTrue(jushoCorroborated(base(), candidate(16.8)))
        assertFalse(jushoCorroborated(base(), candidate(16.8, ban = "15")))
        assertFalse(jushoCorroborated(base().copy(town = "浅間町", chome = "1丁目"), candidate(16.8)))
        assertFalse(jushoCorroborated(base().copy(block = null), candidate(16.8)))
        assertEquals("高島2丁目", normalizeTownChome("高島二丁目"))
        assertEquals("高島12丁目", normalizeTownChome("高島十二丁目"))
        assertEquals("高島20丁目", normalizeTownChome("高島二十丁目"))
        assertEquals("高島21丁目", normalizeTownChome("高島二十一丁目"))
    }

    @Test
    fun applyAppendsGoToExistingBanAddress() {
        val result = applyJushoGo(base(), candidate(16.8))
        assertEquals("横浜市西区高島2丁目14番2号", result.reportAddress)
        assertEquals("神奈川県横浜市西区高島2丁目14番2号", result.canonicalAddress)
        assertEquals("14", result.block)
        assertEquals("2", result.houseNumber)
        // 町名レベルの表示（areaText）は変えない。
        assertEquals("横浜市西区高島2丁目", result.areaText)
    }

    @Test
    fun applyDoesNotAppendGoToDifferentBlockWithSameSuffix() {
        // 候補4番2号を、既存の14番へ末尾一致で足してはいけない。
        val result = applyJushoGo(base(), candidate(10.0, ban = "4"))
        assertEquals("横浜市西区高島二丁目4番2号", result.reportAddress)
    }

    @Test
    fun applyFallsBackToCandidateAddressWithoutPrefecture() {
        val noBan = base().copy(
            canonicalAddress = "神奈川県横浜市西区高島2丁目",
            reportAddress = "横浜市西区高島2丁目",
            block = null,
        )
        val result = applyJushoGo(noBan, candidate(10.0))
        assertEquals("横浜市西区高島二丁目14番2号", result.reportAddress)
        assertEquals("神奈川県横浜市西区高島二丁目14番2号", result.canonicalAddress)
    }
}
