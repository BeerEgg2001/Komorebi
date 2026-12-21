package com.beeregg2001.komorebi.data.keybinding

/**
 * 数字キーに放送局を割り当てるときの単位。
 *
 * テレビの「チャンネル設定」は放送波ごとに持つのが普通だが、
 * **本アプリには放送波を切り替えるキーが無い**ため、放送波を跨いで
 * 選局したい場合もある。どちらが便利かは利用者の環境によるため選べるようにした。
 */
enum class ChannelAssignMode {
    /**
     * 放送波ごとに1組ずつ持つ。テレビと同じ挙動。
     *
     * 地デジの「4」と BS の「4」を別々に指定できる。
     * **いま見ている放送波の中だけで選局する**ため、地デジを見ているときに
     * BS の局へ数字キーで移ることはできない。
     */
    PER_TYPE,

    /**
     * 放送波を問わず1組だけ持つ。
     *
     * よく見る局を放送波に関係なく12個へ集約できる。地デジを見ていても
     * 「4」に BS の局を指定していればそちらへ移れる。
     */
    SHARED;

    companion object {
        val DEFAULT = PER_TYPE

        fun from(name: String?): ChannelAssignMode =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** [ChannelAssignMode.SHARED] のときに使う、放送波を表さない擬似的なキー。 */
const val SHARED_ASSIGN_SCOPE = "*"
