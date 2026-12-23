package com.beeregg2001.komorebi.data.recshelf

import com.google.gson.Gson
import java.io.File

/**
 * まだ送れていない報告。端末のファイルに残し、アプリを終了しても失わない。
 *
 * 録画ごとに1件だけ持つ。残すのは、いちばん先まで見た報告(あとで頭から見直しても、見終わったことが消えないように)。
 */
class ReportQueue(private val file: File, private val limit: Int = 500) {
    private val gson = Gson()
    private val items = LinkedHashMap<String, PositionReport>()

    init {
        runCatching {
            if (file.exists()) {
                gson.fromJson(file.readText(), Array<PositionReport>::class.java)?.forEach { items[keyOf(it)] = it }
            }
        }
    }

    private fun keyOf(report: PositionReport) = "${report.backend}/${report.videoId}"

    @Synchronized
    fun add(report: PositionReport) {
        val key = keyOf(report)
        val old = items[key]
        if (old != null && old.position > report.position) return
        items.remove(key)
        items[key] = report
        while (items.size > limit) items.remove(items.keys.first())
        save()
    }

    @Synchronized
    fun snapshot(): List<PositionReport> = items.values.toList()

    /** 送った報告を消す。送っている間に新しい報告に置き換わっていたら、残す */
    @Synchronized
    fun remove(report: PositionReport) {
        if (items[keyOf(report)] != report) return
        items.remove(keyOf(report))
        save()
    }

    @Synchronized
    fun clear() {
        items.clear()
        save()
    }

    private fun save() {
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(gson.toJson(items.values.toList()))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
