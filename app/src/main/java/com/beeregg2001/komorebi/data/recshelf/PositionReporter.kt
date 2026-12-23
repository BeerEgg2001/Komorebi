package com.beeregg2001.komorebi.data.recshelf

import android.content.Context
import com.beeregg2001.komorebi.data.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 視聴位置を、設定した送信先に報告する。送信先が空なら何もしない。
 * つながらないときは端末に溜めて、アプリが動いている間、ときどき送り直す。
 */
@Singleton
class PositionReporter @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: SettingsRepository
) {
    private val queue by lazy { ReportQueue(File(context.filesDir, "recshelf_reports.json")) }
    private val sender by lazy { HttpReportSender() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** アプリの起動時に1回呼ぶ(前回送れなかった分を送る) */
    fun start() {
        scope.launch {
            while (true) {
                runCatching { flush() }
                withTimeoutOrNull(RETRY_MS) { wake.receive() }
            }
        }
    }

    fun report(videoId: Int, positionSeconds: Double, durationSeconds: Double) {
        if (videoId <= 0 || positionSeconds <= 0.0 || durationSeconds <= 0.0) return
        val now = System.currentTimeMillis() // 日時は呼んだ時点
        scope.launch {
            if (reportEndpoint(settings.recShelfReportUrl.first()) == null) return@launch
            val backend = settings.backendType.first().lowercase()
            queue.add(PositionReport(backend, videoId, positionSeconds, durationSeconds, formatWatchedAt(now)))
            wake.trySend(Unit)
        }
    }

    private suspend fun flush() {
        val endpoint = reportEndpoint(settings.recShelfReportUrl.first())
        if (endpoint == null) {
            queue.clear() // 送信先を消したら、溜めた分も捨てる
            return
        }
        sendReports(queue) { sender.post(endpoint, it) }
    }

    private companion object {
        const val RETRY_MS = 60_000L
    }
}
