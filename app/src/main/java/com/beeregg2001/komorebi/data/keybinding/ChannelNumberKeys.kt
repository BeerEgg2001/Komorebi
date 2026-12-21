package com.beeregg2001.komorebi.data.keybinding

import android.view.KeyEvent

/**
 * リモコンの数字キーと、放送局のリモコンキーID の対応。
 *
 * テレビのリモコンの「1」〜「12」を押すと、その番号の放送局へ切り替わる操作に合わせている。
 * `KEYCODE_0` が 10 に対応するのは、日本のテレビのリモコンで「10」のキーが
 * `KEYCODE_0` を送るため (Issue #102 で実機の確認報告あり)。
 *
 * 11・12 は `KEYCODE_11` / `KEYCODE_12` という専用のキーコードがある。
 * SONY BRAVIA のリモコンで実際に送られることが報告されている。
 *
 * **この対応は [KeyAction] とは別に持つ。** 論理アクションは「1つのアクションに
 * 1つ以上のキー」という形だが、こちらは「キーごとに違う番号へ結び付く」ためで、
 * 同じ仕組みに乗せると不自然になる。そのため学習UI での割り当て変更の対象にもしない。
 */
object ChannelNumberKeys {

    /** keyCode → リモコンキーID。 */
    private val keyCodeToRemoconId: Map<Int, Int> = buildMap {
        put(KeyEvent.KEYCODE_1, 1)
        put(KeyEvent.KEYCODE_2, 2)
        put(KeyEvent.KEYCODE_3, 3)
        put(KeyEvent.KEYCODE_4, 4)
        put(KeyEvent.KEYCODE_5, 5)
        put(KeyEvent.KEYCODE_6, 6)
        put(KeyEvent.KEYCODE_7, 7)
        put(KeyEvent.KEYCODE_8, 8)
        put(KeyEvent.KEYCODE_9, 9)
        // 日本のリモコンの「10」は KEYCODE_0 を送る
        put(KeyEvent.KEYCODE_0, 10)
        put(KeyEvent.KEYCODE_11, 11)
        put(KeyEvent.KEYCODE_12, 12)
    }

    /** このキーが選局用の数字キーなら、対応するリモコンキーID を返す。 */
    fun remoconIdOf(keyCode: Int): Int? = keyCodeToRemoconId[keyCode]

    /** 設定画面での説明用。「1〜9 / 10 / 11 / 12」のように見せる。 */
    val description: String = "1〜9・10・11・12"
}
