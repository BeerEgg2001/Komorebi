package com.beeregg2001.komorebi.common

/**
 * 利用者が十字キーでカーソルを動かした回数を数える。
 *
 * 画面の復帰や読み込み完了を待ってから当てるフォーカス要求は、待っている間に利用者が
 * 別の項目へ移っていると、カーソルを引き戻してしまう。要求を始めた時点の値を控えておき、
 * 値が進んでいたら古い要求として捨てる。
 */
object UserNavigation {
    @Volatile
    var generation: Long = 0L
        private set

    fun onDirectionKey() {
        generation++
    }

    fun unchangedSince(since: Long): Boolean = generation == since
}
