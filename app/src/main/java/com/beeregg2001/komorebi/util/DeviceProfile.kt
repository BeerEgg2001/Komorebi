package com.beeregg2001.komorebi.util

import android.app.ActivityManager
import android.content.Context

/**
 * 端末の性能に応じた設定値をまとめる。
 * Fire TV Stick 4K(第1世代, RAM 1.5GB)や 2GB 級の端末は「低スペック」として扱う。
 */
data class DeviceProfile(val isLowSpec: Boolean) {
    /** 画像のメモリキャッシュに使うヒープの割合 */
    val imageMemoryCachePercent: Double get() = if (isLowSpec) 0.12 else 0.25

    /** カード画像のフェード表示。低スペック端末では合成負荷を避ける */
    val useImageCrossfade: Boolean get() = !isLowSpec

    /** 録画再生の先読みバッファ */
    val videoBufferBytes: Int get() = (if (isLowSpec) 48 else 150) * 1024 * 1024
    val videoMinBufferMs: Int get() = if (isLowSpec) 20_000 else 30_000
    val videoMaxBufferMs: Int get() = if (isLowSpec) 60_000 else 120_000

    companion object {
        private const val LOW_SPEC_TOTAL_MEMORY_MB = 2200L

        @Volatile
        private var cached: DeviceProfile? = null

        fun of(context: Context): DeviceProfile = cached ?: run {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val totalMb = info.totalMem / (1024L * 1024L)
            DeviceProfile(am.isLowRamDevice || totalMb < LOW_SPEC_TOTAL_MEMORY_MB)
                .also { cached = it }
        }
    }
}
