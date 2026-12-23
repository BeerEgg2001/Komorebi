package com.beeregg2001.komorebi.data.recshelf

import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** 溜まっている報告を、古い順に送る。送れなくなったら、そこでやめる(残りは次の回)。 */
fun sendReports(queue: ReportQueue, post: (PositionReport) -> Int) {
    for (report in queue.snapshot()) {
        val code = runCatching { post(report) }.getOrNull() ?: return
        when {
            code in 200..299 -> queue.remove(report)
            code == 400 || code == 422 -> queue.remove(report) // 送り直しても受け付けられない
            else -> return // 404・5xx など。送信先の設定やサーバーが直れば送れる
        }
    }
}

class HttpReportSender {
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    /** HTTP の状態コードを返す。つながらないときは例外 */
    fun post(endpoint: String, report: PositionReport): Int {
        val body = gson.toJson(report).toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(endpoint).post(body).build()
        return client.newCall(request).execute().use { it.code }
    }
}
