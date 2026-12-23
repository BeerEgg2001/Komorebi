package com.beeregg2001.komorebi.data.recshelf

import com.google.gson.annotations.SerializedName
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 視聴位置の報告1件。JSON の形は README の「視聴位置の報告」が正。 */
data class PositionReport(
    /** 録画番組 ID が、どのシステムの番号か("konomitv" など) */
    @SerializedName("backend") val backend: String,
    @SerializedName("video_id") val videoId: Int,
    /** 視聴位置(秒) */
    @SerializedName("position") val position: Double,
    /** 録画の長さ(秒) */
    @SerializedName("duration") val duration: Double,
    /** その位置を見ていた日時(ISO 8601、タイムゾーンつき) */
    @SerializedName("watched_at") val watchedAt: String
)

fun formatWatchedAt(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date(millis))

/** 入力されたアドレスから、送信先の URL を作る。パスがなければ RecShelf の API のパスを足す。空・不正なら null */
fun reportEndpoint(input: String): String? {
    val text = input.trim().trimEnd('/')
    if (text.isEmpty()) return null
    val url = if (text.startsWith("http://") || text.startsWith("https://")) text else "http://$text"
    val rest = url.substringAfter("://")
    if (rest.isEmpty() || rest.startsWith("/") || rest.any { it.isWhitespace() }) return null
    return if ('/' in rest) url else "$url/api/playback/report"
}
