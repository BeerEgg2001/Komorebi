package com.beeregg2001.komorebi.data.keybinding

import android.view.KeyEvent

/**
 * そのアクションがどの画面で意味を持つか。
 *
 * 設定画面で「ライブ視聴」「録画再生」に分けて見せるために使う。
 * 全アクションを1つの長いリストで並べると、どちらで効くのか利用者に伝わらない。
 */
enum class ActionScope { LIVE, VIDEO, BOTH }

/**
 * リモコン操作の論理アクション。
 *
 * 画面側は生の keyCode ではなくこの値で分岐する。keyCode との対応は
 * [KeyBindingRepository] が保持しており、利用者が割り当てを変えられる。
 *
 * Android TV 端末のリモコンは、同じ「番組表」ボタンでもメーカーごとに違う keyCode を送る。
 * 独自の keyCode を使う機種もあるため、実装側で機種を網羅する方針は成り立たない。
 * 利用者自身が割り当てられるようにすることで、機種対応を実装の問題から外す。
 *
 * [defaultKeyCodes] が Set なのは、1つのアクションに複数の keyCode が対応する場合があるため。
 * 例えば「次のチャプター」は機種によって MEDIA_NEXT / MEDIA_SKIP_FORWARD / MEDIA_STEP_FORWARD の
 * いずれかが飛んでくる。既定値はこれらをまとめて受けており、その挙動をそのまま引き継ぐ。
 *
 * 設計の詳細は docs/design/key_binding.md を参照。
 */
enum class KeyAction(
    val displayName: String,
    val scope: ActionScope,
    val defaultKeyCodes: Set<Int>
) {
    // --- ライブ視聴 ---
    CHANNEL_UP("次のチャンネル", ActionScope.LIVE, setOf(KeyEvent.KEYCODE_CHANNEL_UP)),
    CHANNEL_DOWN("前のチャンネル", ActionScope.LIVE, setOf(KeyEvent.KEYCODE_CHANNEL_DOWN)),
    OPEN_GUIDE("番組表を開く", ActionScope.LIVE, setOf(KeyEvent.KEYCODE_GUIDE)),
    SHOW_INFO("番組情報", ActionScope.LIVE, setOf(KeyEvent.KEYCODE_INFO)),

    // --- 録画再生 ---
    PLAY_PAUSE("再生 / 一時停止", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)),
    PLAY("再生", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_PLAY)),
    PAUSE("一時停止", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_PAUSE)),
    STOP("停止", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_STOP)),
    SEEK_BACKWARD("巻き戻し", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_REWIND)),
    SEEK_FORWARD("早送り", ActionScope.VIDEO, setOf(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)),
    CHAPTER_PREV(
        "前のチャプター",
        ActionScope.VIDEO,
        setOf(
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD
        )
    ),
    CHAPTER_NEXT(
        "次のチャプター",
        ActionScope.VIDEO,
        setOf(
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
            KeyEvent.KEYCODE_MEDIA_STEP_FORWARD
        )
    ),

    // --- 両方 ---
    TOGGLE_CAPTIONS("字幕の切り替え", ActionScope.BOTH, setOf(KeyEvent.KEYCODE_CAPTIONS)),

    // 音声切替キーは SONY BRAVIA のリモコンなどが送ってくる (Issue #102 で実機の報告あり)
    TOGGLE_AUDIO(
        "音声の切り替え",
        ActionScope.LIVE,
        setOf(KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK)
    );

    companion object {
        /** 設定画面で [scope] ごとに並べるための絞り込み。BOTH は両方に出す。 */
        fun forScope(scope: ActionScope): List<KeyAction> = entries.filter {
            it.scope == scope || it.scope == ActionScope.BOTH
        }
    }
}
