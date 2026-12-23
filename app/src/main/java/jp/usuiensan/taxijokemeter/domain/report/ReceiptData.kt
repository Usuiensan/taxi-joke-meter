package jp.usuiensan.taxijokemeter.domain.report

import jp.usuiensan.taxijokemeter.domain.model.FareAdjustmentType
import jp.usuiensan.taxijokemeter.domain.model.FareRule
import jp.usuiensan.taxijokemeter.domain.model.TripStatus
import java.time.Instant

data class ReceiptPlaceData(
    val type: String,
    val sequence: Int,
    val recordedAt: Instant,
    val address: String?,
    val landmarkName: String?,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val roadName: String? = null,
) {
    /** 住所→施設名→座標の順で、記録済みの地点情報があれば必ず何か出る表示文字列。 */
    val displayText: String?
        get() = address?.takeIf(String::isNotBlank)
            ?: landmarkName?.takeIf(String::isNotBlank)
            ?: if (latitude != null && longitude != null) {
                "%.6f, %.6f".format(java.util.Locale.US, latitude, longitude)
            } else null
}
data class ReceiptChargeData(val type: String, val amountYen: Long, val label: String?)

data class ReceiptData(
    val tripId: String,
    val serviceDate: String?,
    val tripNumber: Int?,
    val status: TripStatus,
    val pickupAt: Instant,
    val pickupPlace: ReceiptPlaceData?,
    val waypoints: List<ReceiptPlaceData>,
    val dropoffAt: Instant?,
    val dropoffPlace: ReceiptPlaceData?,
    val passengerCount: Int,
    val actualDistanceMeters: Long,
    val chargeableDistanceMeters: Long,
    val lowSpeedSeconds: Long,
    val meteredFareYen: Long,
    val fareAdjustmentType: FareAdjustmentType,
    val fareAdjustmentPercent: Int,
    val adjustedMeteredFareYen: Long,
    val fareCharges: List<ReceiptChargeData>,
    val tollCharges: List<ReceiptChargeData>,
    val fareTotalYen: Long,
    val tollTotalYen: Long,
    val totalFareYen: Long,
    val fareRuleSnapshot: FareRule?,
    val dutySessionId: String = tripId,
)
