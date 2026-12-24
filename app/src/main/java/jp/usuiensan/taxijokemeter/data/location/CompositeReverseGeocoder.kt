package jp.usuiensan.taxijokemeter.data.location

import jp.usuiensan.taxijokemeter.domain.location.JUSHO_GO_MAX_ACCURACY_METERS
import jp.usuiensan.taxijokemeter.domain.location.ReverseGeocodeResult
import jp.usuiensan.taxijokemeter.domain.location.ReverseGeocoder
import jp.usuiensan.taxijokemeter.domain.location.applyJushoGo
import jp.usuiensan.taxijokemeter.domain.location.jushoCorroborated
import jp.usuiensan.taxijokemeter.domain.location.shouldAdoptJushoGo
import kotlinx.coroutines.CancellationException

/**
 * 合成順序: オフラインDB（主）→ ORS → Google。
 * - オフラインで結果が完結している（通り名まで取れている）場合は通信しない。
 * - オフライン結果はあるが通り名が無い場合は、ORS に通り名だけを聞いてマージする。
 * - オフラインが null の場合は ORS、それも null なら Google にフォールバックする。
 * - GPS精度が15m以内のときだけ、住居表示「号」をサーバーAPI
 *   （go.usuiensan.dev /api/jusho、国土地理院 基礎番号点）で補完する。
 *   圏外・データなし・曖昧な場合は従来の「番」表示のまま。
 */
class CompositeReverseGeocoder(
    private val offline: ReverseGeocoder,
    private val ors: ReverseGeocoder,
    private val google: ReverseGeocoder,
    private val jusho: JushoGoResolver = JushoGoResolver(),
) : ReverseGeocoder {
    override suspend fun reverseGeocode(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double?,
    ): ReverseGeocodeResult? {
        val base = baseResult(latitude, longitude) ?: return null
        return withJushoGo(base, latitude, longitude, accuracyMeters)
    }

    private suspend fun baseResult(latitude: Double, longitude: Double): ReverseGeocodeResult? {
        val offlineResult = offline.reverseGeocode(latitude, longitude)
        if (offlineResult != null) {
            if (offlineResult.roadName != null) return offlineResult
            val orsRoadName = try {
                ors.reverseGeocode(latitude, longitude)?.roadName
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                null
            }
            return if (orsRoadName != null) offlineResult.copy(roadName = orsRoadName) else offlineResult
        }
        val orsResult = try {
            ors.reverseGeocode(latitude, longitude)
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }
        return orsResult ?: google.reverseGeocode(latitude, longitude)
    }

    private suspend fun withJushoGo(
        base: ReverseGeocodeResult,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Double?,
    ): ReverseGeocodeResult {
        if (accuracyMeters == null || accuracyMeters > JUSHO_GO_MAX_ACCURACY_METERS) return base
        if (base.reportAddress?.trim()?.endsWith("号") == true) return base
        val result = try {
            jusho.lookup(latitude, longitude)
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        } ?: return base
        val corroborated = jushoCorroborated(base, result.nearest)
        if (!shouldAdoptJushoGo(accuracyMeters, result.nearest, result.second, corroborated)) {
            return base
        }
        return applyJushoGo(base, result.nearest)
    }
}
