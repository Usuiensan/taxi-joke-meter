package jp.usuiensan.taxijokemeter.domain.location

interface ReverseGeocoder {
    // accuracyMeters は住居表示「号」のような細かい補完の可否判定に使う。
    // 不明なら null（細かい補完はしない）。
    suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double? = null,
    ): ReverseGeocodeResult?
}

const val PRECISE_MAX_METERS = 30.0
const val BLOCK_MAX_METERS = 100.0
const val TOWN_MAX_METERS = 300.0

data class ReverseGeocodeAddress(
    val canonicalAddress: String?,
    val reportAddress: String?,
    val featureName: String?,
    val featureDetail: String?,
    val roadName: String? = null,
    val areaText: String? = null,
    val municipality: String? = null,
    val town: String? = null,
    val chome: String? = null,
    val aza: String? = null,
    val block: String? = null,
    val houseNumber: String? = null,
)

data class ReverseGeocodeResult(
    val canonicalAddress: String?,
    val reportAddress: String?,
    val landmarkName: String?,
    val landmarkDetail: String?,
    val roadName: String? = null,
    val areaText: String? = null,
    val facilityName: String? = null,
    val municipality: String? = null,
    val town: String? = null,
    val chome: String? = null,
    val aza: String? = null,
    val block: String? = null,
    val houseNumber: String? = null,
    val formattedAddress: String? = null,
)

fun reportAddressForAccuracy(result: ReverseGeocodeResult, accuracyMeters: Double): String? {
    val municipality = result.municipality?.trim()?.takeIf(::isJapaneseDisplayText)
    val area = result.areaText?.trim()?.takeIf(::isJapaneseDisplayText)
        ?: listOfNotNull(municipality, result.town?.trim()?.takeIf(::isJapaneseDisplayText), result.chome?.trim()?.takeIf(::isJapaneseDisplayText))
            .distinct().joinToString("").takeIf(String::isNotEmpty)
    return when {
        accuracyMeters <= PRECISE_MAX_METERS -> result.reportAddress?.trim()?.takeIf(::isJapaneseDisplayText) ?: area
        accuracyMeters <= BLOCK_MAX_METERS -> area
        else -> municipality
    }
}

// 通り名は隣の道と取り違え得るため、現在地表示と同じく精度30m以内のときだけ使う。
fun roadNameForAccuracy(roadName: String?, accuracyMeters: Double?): String? =
    roadName?.takeIf { accuracyMeters != null && accuracyMeters <= PRECISE_MAX_METERS }

fun addressDisplay(address: String?, facilityName: String?): String? {
    val trimmedAddress = address?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val trimmedFacility = facilityName?.trim()?.takeIf(String::isNotEmpty) ?: return trimmedAddress
    if (trimmedAddress == trimmedFacility) return null
    if (!trimmedAddress.endsWith(trimmedFacility)) return trimmedAddress

    val separatorIndex = trimmedAddress.length - trimmedFacility.length - 1
    return trimmedAddress.takeIf {
        separatorIndex >= 0 && it[separatorIndex].let { char -> char.isWhitespace() || char == '、' || char == ',' }
    }?.substring(0, separatorIndex)?.trim()?.takeIf(String::isNotEmpty) ?: trimmedAddress
}

fun mapReverseGeocode(address: ReverseGeocodeAddress?): ReverseGeocodeResult? {
    if (address == null) return null
    return ReverseGeocodeResult(
        canonicalAddress = address.canonicalAddress?.trim()?.takeIf(String::isNotEmpty),
        reportAddress = address.reportAddress?.trim()?.takeIf(String::isNotEmpty),
        landmarkName = facilityName(address),
        landmarkDetail = null,
        roadName = address.roadName?.trim()?.takeIf(::isJapaneseDisplayText),
        areaText = address.areaText?.trim()?.takeIf(String::isNotEmpty),
        facilityName = facilityName(address),
        municipality = address.municipality,
        town = address.town,
        chome = address.chome,
        aza = address.aza,
        block = address.block,
        houseNumber = address.houseNumber,
        formattedAddress = address.canonicalAddress,
    )
}

fun japaneseAddress(locality: String?, subLocality: String?, subThoroughfare: String?, addressLine: String?, thoroughfare: String? = null): String? {
    val parts = listOf(locality, subLocality, thoroughfare, subThoroughfare)
        .mapNotNull { it?.trim()?.takeIf(::isJapaneseAddressPart) }
        .distinct()
    val fields = parts.joinToString("")
    val line = addressLine?.let(::cleanJapaneseAddressLine)
    val lineContainsFields = line != null && parts.count { it in line || it in addressLine.orEmpty() } >= 2
    return (line?.takeIf { (looksLikeAddress(it) || lineContainsFields) && it.length >= fields.length } ?: fields.takeIf { it.isNotEmpty() } ?: line)
        ?.takeIf(String::isNotEmpty)
}

fun japaneseRoadName(thoroughfare: String?, featureName: String?): String? =
    listOf(thoroughfare, featureName).firstOrNull { value ->
        value?.trim()?.let { isJapaneseDisplayText(it) && (it.contains("通り") || it.contains("街道") || it.contains("国道") || it.contains("県道") || it.contains("府道") || it.contains("環七")) } == true
    }?.trim()

private fun isJapaneseDisplayText(value: String): Boolean = value.any { it in '\u3040'..'\u30ff' || it in '\u3400'..'\u9fff' }

private fun isJapaneseAddressPart(value: String): Boolean = isJapaneseDisplayText(value) || value.matches(Regex("[0-9０-９-]+"))

private fun looksLikeAddress(value: String): Boolean = value.matches(Regex(".*(丁目|番地?|号|^[0-9０-９-]+$).*"))

private fun cleanJapaneseAddressLine(value: String): String? {
    if (!isJapaneseDisplayText(value)) return null
    return value.trim()
        .replace(Regex("〒?\\d{3}-?\\d{4}\\s*"), "")
        .replace(Regex("^(日本[、,\\s]*)"), "")
        .replace(Regex("^(北海道|東京都|京都府|大阪府|.{2,3}県)"), "")
        .replace(Regex("[、,]"), "")
        .map { char ->
            when (char) {
                in '０'..'９' -> ('0'.code + (char.code - '０'.code)).toChar()
                '\u2212', '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\uFF0D' -> '-'
                else -> char
            }
        }
        .joinToString("")
        .trim()
        .takeIf { it.isNotEmpty() }
}

private fun facilityName(address: ReverseGeocodeAddress): String? = address.featureName?.trim()?.takeIf {
    isJapaneseDisplayText(it) && it != address.roadName && !looksLikeAddress(it)
}

// ---- 住居表示「号」補完（国土地理院 基礎番号点、サーバーAPI経由） ----
// 基礎番号点は街区縁上のフロンテージ中央付近で、間隔は10〜15m程度。
// 号は隣と取り違えやすいため、通り名（30m）より厳しい条件でだけ付ける。
// 基礎番号は実在の住居番号そのものではない点にも注意（対応する建物が
// 無い番号もあり得る）ので、条件を満たさなければ従来の「番」表示に留める。
const val JUSHO_GO_MAX_ACCURACY_METERS = 15.0

data class JushoCandidate(
    val address: String,
    val municipality: String,
    val town: String,
    val ban: String,
    val go: String,
    val distanceMeters: Double,
)

/**
 * 号を採用してよいか。
 * - 精度15m以内が前提（フロンテージ間隔10〜15mと同程度まで）。
 * - オフライン住所の町名・丁目と番が一致する（裏付けあり）場合は、
 *   採用点まで25m以内（道路を挟んだ街区縁でも届く距離）かつ
 *   次点（別の番・号）より3m以上近いこと。
 * - 裏付けが無い場合は精度10m以内・採用点15m以内・次点より8m以上
 *   近い場合だけ。
 */
fun shouldAdoptJushoGo(
    accuracyMeters: Double?,
    nearest: JushoCandidate?,
    second: JushoCandidate?,
    corroborated: Boolean,
): Boolean {
    if (accuracyMeters == null || nearest == null) return false
    if (accuracyMeters > JUSHO_GO_MAX_ACCURACY_METERS) return false
    if (nearest.go.isBlank() || nearest.ban.isBlank()) return false
    val margin = second?.let { it.distanceMeters - nearest.distanceMeters }
    return if (corroborated) {
        nearest.distanceMeters <= 25.0 && (margin == null || margin >= 3.0)
    } else {
        accuracyMeters <= 10.0 && nearest.distanceMeters <= 15.0 &&
            (margin == null || margin >= 8.0)
    }
}

// 町名・丁目の表記ゆれ（高島二丁目 / 高島2丁目）を吸収して比べる。
internal fun normalizeTownChome(value: String): String {
    val digits = mapOf(
        '一' to "1", '二' to "2", '三' to "3", '四' to "4", '五' to "5",
        '六' to "6", '七' to "7", '八' to "8", '九' to "9",
    )
    return value.replace(Regex("([一二三四五六七八九十]+)丁目")) { match ->
        val numeral = match.groupValues[1]
        val number = when {
            numeral == "十" -> "10"
            numeral.startsWith("十") -> "1" + (digits[numeral[1]] ?: "")
            numeral.endsWith("十") && numeral.length == 2 -> (digits[numeral[0]] ?: "") + "0"
            numeral.length == 3 && numeral[1] == '十' ->
                (digits[numeral[0]] ?: "") + (digits[numeral[2]] ?: "")
            else -> digits[numeral.singleOrNull()] ?: numeral
        }
        number + "丁目"
    }
}

/** オフライン等の既存住所が、候補の町名・丁目と番で裏付けになるか。 */
fun jushoCorroborated(base: ReverseGeocodeResult, candidate: JushoCandidate): Boolean {
    val baseTown = listOfNotNull(base.town, base.chome).joinToString("")
    if (baseTown.isEmpty() || base.block.isNullOrBlank()) return false
    return normalizeTownChome(baseTown) == normalizeTownChome(candidate.town) &&
        base.block == candidate.ban
}

/**
 * 採用した号を住所へ反映する。既存住所が「…14番」で終わっていれば
 * 「2号」を足すだけにし、表記は既存側を保つ。そうでなければ候補の
 * 住所（都道府県付き）から都道府県を落として使う。
 */
fun applyJushoGo(base: ReverseGeocodeResult, candidate: JushoCandidate): ReverseGeocodeResult {
    // 既存表記を保つのは町名・丁目と番が一致するときだけ。末尾一致だけだと
    // 候補4番が既存14番に号を足すような取り違えになる。
    val suffix = candidate.ban + "番"
    fun withGo(address: String?): String? {
        if (!jushoCorroborated(base, candidate)) return null
        val trimmed = address?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return if (trimmed.endsWith(suffix)) trimmed + candidate.go + "号" else null
    }
    val report = withGo(base.reportAddress)
        ?: candidate.address.replace(Regex("^(北海道|東京都|京都府|大阪府|.{2,3}県)"), "")
    val canonical = withGo(base.canonicalAddress) ?: candidate.address
    return base.copy(
        canonicalAddress = canonical,
        reportAddress = report,
        block = candidate.ban,
        houseNumber = candidate.go,
        formattedAddress = canonical,
    )
}
