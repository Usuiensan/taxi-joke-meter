package jp.usuiensan.taxijokemeter.data.location

import android.util.Log
import jp.usuiensan.taxijokemeter.domain.location.JushoCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 住居表示「号」の解決を go.usuiensan.dev の /api/jusho に聞く。
 * サーバー側が国土地理院ベクトルタイル提供実験 experimental_jhj の
 * 基礎番号点を引いて、最寄り点と次点（別の番・号）を返す。
 * 圏外・データなし（住居表示未実施地区）・失敗時は null で、
 * 呼び出し側は従来の「番」表示にフォールバックする。
 */
class JushoGoResolver(
    private val endpoint: String = ENDPOINT,
) {
    data class Result(val nearest: JushoCandidate, val second: JushoCandidate?)

    suspend fun lookup(latitude: Double, longitude: Double): Result? =
        withContext(Dispatchers.IO) {
            val connection = (URL("$endpoint?lat=$latitude&lon=$longitude")
                .openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            try {
                val status = connection.responseCode
                if (status !in 200..299) {
                    Log.w(TAG, "jusho HTTP error $status")
                    return@withContext null
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                parseJushoResponse(body)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "jusho request error", exception)
                null
            } finally {
                connection.disconnect()
            }
        }

    private companion object {
        const val TAG = "JushoGoResolver"
        const val ENDPOINT = "https://go.usuiensan.dev/api/jusho"
    }
}

internal fun parseJushoResponse(body: String): JushoGoResolver.Result? {
    val root = JSONObject(body)
    if (!root.optBoolean("found")) return null
    fun candidate(name: String): JushoCandidate? {
        val obj = root.optJSONObject(name) ?: return null
        val go = obj.optString("go").takeIf(String::isNotBlank) ?: return null
        val ban = obj.optString("ban").takeIf(String::isNotBlank) ?: return null
        val distance = obj.optDouble("distanceMeters", Double.NaN)
        if (!distance.isFinite()) return null
        return JushoCandidate(
            address = obj.optString("address"),
            municipality = obj.optString("municipality"),
            town = obj.optString("town"),
            ban = ban,
            go = go,
            distanceMeters = distance,
        )
    }
    val nearest = candidate("nearest") ?: return null
    return JushoGoResolver.Result(nearest, candidate("second"))
}
