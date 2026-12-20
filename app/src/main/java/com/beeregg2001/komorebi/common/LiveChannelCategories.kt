package com.beeregg2001.komorebi.common

/** ライブ一覧・ミニチャンネル一覧・番組表で共用する放送種別。 */
object LiveChannelCategories {
    val orderedTypes = listOf("GR", "BS", "CS", "CATV", "SKY", "BS4K")
    private val typesWithoutCatv = orderedTypes - "CATV"

    fun epgTypes(backend: String): List<String> =
        if (backend == "KONOMITV") orderedTypes else typesWithoutCatv

    fun label(type: String): String = when (type) {
        "GR" -> "地デジ"
        "SKY" -> "スカパー"
        else -> type
    }
}
