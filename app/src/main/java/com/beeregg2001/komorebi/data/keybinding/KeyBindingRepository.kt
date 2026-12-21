package com.beeregg2001.komorebi.data.keybinding

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.beeregg2001.komorebi.data.dataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 論理アクション ([KeyAction]) と keyCode の対応を保持する。
 *
 * 保存形式はアクション名をキーにした JSON を1つの Preferences キーへ入れる。
 * アクションごとに Preferences キーを増やすと、アクションを足すたびに
 * SettingsRepository 側が膨らんでいくため。
 *
 * ```json
 * {"CHANNEL_UP": [166], "OPEN_GUIDE": [172]}
 * ```
 *
 * **既定値は保存しない。** 保存済みの JSON に無いアクションは [KeyAction.defaultKeyCodes] を使う。
 * こうしておくと、あとから既定値を変えたときに「一度も設定していない利用者」には
 * 新しい既定値がそのまま反映される。
 *
 * 設計の詳細は docs/design/key_binding.md を参照。
 */
@Singleton
class KeyBindingRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "KeyBindingRepository"

        val KEY_BINDINGS = stringPreferencesKey("key_bindings")

        /**
         * どのアクションにも割り当てられていないキーが押されたときの keyCode。
         * 利用者が自分のリモコンの keyCode を自力で調べられるよう、設定画面に出す。
         */
        val LAST_UNASSIGNED_KEY_CODE = intPreferencesKey("last_unassigned_key_code")

        /**
         * リモコンの数字キーに割り当てるチャンネル。テレビの「チャンネル設定」に相当する。
         *
         * ```json
         * {"GR": {"4": "gr041-1"}, "BS": {"4": "bs141"}}
         * ```
         *
         * 外側のキーは放送波 ([Channel.type] と同じ "GR" / "BS" / "CS" など)、
         * 内側のキーはリモコン番号 (1〜12)、値はチャンネルの表示ID。
         * [ChannelAssignMode.SHARED] のときは放送波の代わりに [SHARED_ASSIGN_SCOPE] を使う。
         *
         * **未設定の番号は remocon_Id による既定の選局になる。**
         */
        val CHANNEL_NUMBER_ASSIGNMENTS = stringPreferencesKey("channel_number_assignments")

        /** 数字キーの割り当てを放送波ごとに持つか、1組だけ持つか。 */
        val CHANNEL_NUMBER_ASSIGN_MODE = stringPreferencesKey("channel_number_assign_mode")
    }

    private fun parse(json: String?): Map<KeyAction, Set<Int>> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            buildMap {
                for (key in obj.keys()) {
                    // 削除されたアクション名が残っていても無視する
                    val action = KeyAction.entries.firstOrNull { it.name == key } ?: continue
                    val arr = obj.optJSONArray(key) ?: continue
                    // ★ 重要: 空のまま保存する。
                    // 別のアクションへキーを移すと、元のアクションは空になる。
                    // ここで空を読み飛ばすと「保存されていない」扱いになり、
                    // 次に読み込んだとき既定値が復活してしまう。そうなると同じ keyCode が
                    // 2つのアクションに付き、byKeyCode (Map) では後勝ちになるため、
                    // 片方の画面でしかキーが効かなくなる。
                    put(action, buildSet { for (i in 0 until arr.length()) add(arr.getInt(i)) })
                }
            }
        }.onFailure {
            // 壊れた JSON を読んでアプリが落ちるより、既定値へ倒したほうが被害が小さい
            Log.w(TAG, "key_bindings の読み込みに失敗したため既定値を使う", it)
        }.getOrDefault(emptyMap())
    }

    /** 保存済みの割り当て。既定値は含まない。 */
    private val storedBindings: Flow<Map<KeyAction, Set<Int>>> =
        context.dataStore.data.map { parse(it[KEY_BINDINGS]) }

    /** 既定値に保存済みの割り当てを重ねた、実際に使われる対応表。 */
    val bindings: Flow<Map<KeyAction, Set<Int>>> = storedBindings.map { stored ->
        KeyAction.entries.associateWith { stored[it] ?: it.defaultKeyCodes }
    }

    val lastUnassignedKeyCode: Flow<Int?> =
        context.dataStore.data.map { it[LAST_UNASSIGNED_KEY_CODE] }

    /**
     * keyCode を解決して [KeyBindingResolver] を得る。
     *
     * 画面側はキー入力のたびに Flow を読むわけにいかないので、
     * 一度解決したものを保持して使う。
     */
    suspend fun resolver(): KeyBindingResolver = KeyBindingResolver(bindings.first())

    /**
     * [action] に [keyCode] を割り当てる。
     *
     * 同じ keyCode が別のアクションに割り当てられていた場合は、そちらから取り除く。
     * 1つのキーが2つのアクションを兼ねると、どちらが動くか利用者に説明できないため。
     */
    suspend fun assign(action: KeyAction, keyCode: Int) {
        context.dataStore.edit { prefs ->
            val current = parse(prefs[KEY_BINDINGS]).toMutableMap()
            // 既定値しか持たないアクションも、競合解消のために明示的に書き出す必要がある
            for (a in KeyAction.entries) if (a !in current) current[a] = a.defaultKeyCodes

            for ((a, codes) in current.toMap()) {
                if (a != action && keyCode in codes) current[a] = codes - keyCode
            }
            current[action] = setOf(keyCode)

            prefs[KEY_BINDINGS] = JSONObject().apply {
                for ((a, codes) in current) put(a.name, org.json.JSONArray(codes.toList()))
            }.toString()
        }
    }

    /** [action] の割り当てを消し、既定値に戻す。 */
    suspend fun resetToDefault(action: KeyAction) {
        context.dataStore.edit { prefs ->
            val current = parse(prefs[KEY_BINDINGS]).toMutableMap()
            current.remove(action)
            prefs[KEY_BINDINGS] = JSONObject().apply {
                for ((a, codes) in current) put(a.name, org.json.JSONArray(codes.toList()))
            }.toString()
        }
    }

    /** すべての割り当てを消し、既定値に戻す。 */
    suspend fun resetAll() {
        context.dataStore.edit { it.remove(KEY_BINDINGS) }
    }

    /**
     * 放送波 → リモコン番号 → チャンネル表示ID の対応。設定していない番号は含まれない。
     *
     * テレビの「チャンネル設定」と同じく、**どの番号にどの局を割り当てるかを
     * 利用者が決められる**ようにするためのもの。
     */
    val channelNumberAssignments: Flow<Map<String, Map<Int, String>>> =
        context.dataStore.data.map { parseChannelAssignments(it[CHANNEL_NUMBER_ASSIGNMENTS]) }

    /** 割り当てを放送波ごとに持つか、1組だけ持つか。 */
    val channelNumberAssignMode: Flow<ChannelAssignMode> =
        context.dataStore.data.map { ChannelAssignMode.from(it[CHANNEL_NUMBER_ASSIGN_MODE]) }

    private fun parseChannelAssignments(json: String?): Map<String, Map<Int, String>> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            buildMap {
                for (scope in obj.keys()) {
                    // 段階6 の初期実装は {"4": "gr041"} という平たい形だった。
                    // 放送波の情報が無く、どちらの組に属するか決められないため読み飛ばす。
                    // 未リリースの形式なので、移行ではなく捨てる判断にしている。
                    val inner = obj.optJSONObject(scope) ?: continue
                    val numbers = buildMap {
                        for (key in inner.keys()) {
                            val number = key.toIntOrNull() ?: continue
                            val id = inner.optString(key).takeIf { it.isNotBlank() } ?: continue
                            put(number, id)
                        }
                    }
                    if (numbers.isNotEmpty()) put(scope, numbers)
                }
            }
        }.onFailure {
            Log.w(TAG, "channel_number_assignments の読み込みに失敗したため既定値を使う", it)
        }.getOrDefault(emptyMap())
    }

    private fun writeChannelAssignments(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        value: Map<String, Map<Int, String>>
    ) {
        prefs[CHANNEL_NUMBER_ASSIGNMENTS] = JSONObject().apply {
            for ((scope, numbers) in value) {
                if (numbers.isEmpty()) continue
                put(scope, JSONObject().apply { for ((n, id) in numbers) put(n.toString(), id) })
            }
        }.toString()
    }

    /** [scope] (放送波、または [SHARED_ASSIGN_SCOPE]) の数字キー [number] に [channelId] を割り当てる。 */
    suspend fun assignChannelNumber(scope: String, number: Int, channelId: String) {
        context.dataStore.edit { prefs ->
            val current = parseChannelAssignments(prefs[CHANNEL_NUMBER_ASSIGNMENTS])
                .mapValues { it.value.toMutableMap() }.toMutableMap()
            current.getOrPut(scope) { mutableMapOf() }[number] = channelId
            writeChannelAssignments(prefs, current)
        }
    }

    /** 数字キー [number] の割り当てを消し、remocon_Id による既定の動作に戻す。 */
    suspend fun clearChannelNumber(scope: String, number: Int) {
        context.dataStore.edit { prefs ->
            val current = parseChannelAssignments(prefs[CHANNEL_NUMBER_ASSIGNMENTS])
                .mapValues { it.value.toMutableMap() }.toMutableMap()
            current[scope]?.remove(number)
            writeChannelAssignments(prefs, current)
        }
    }

    /** 数字キーの割り当てをすべて消す。**両方の持ち方をまとめて消す。** */
    suspend fun clearAllChannelNumbers() {
        context.dataStore.edit { it.remove(CHANNEL_NUMBER_ASSIGNMENTS) }
    }

    suspend fun setChannelNumberAssignMode(mode: ChannelAssignMode) {
        context.dataStore.edit { it[CHANNEL_NUMBER_ASSIGN_MODE] = mode.name }
    }

    suspend fun recordUnassignedKey(keyCode: Int) {
        context.dataStore.edit { it[LAST_UNASSIGNED_KEY_CODE] = keyCode }
    }
}

/**
 * keyCode から論理アクションを引くための、解決済みの対応表。
 *
 * キー入力のたびに DataStore を読むことはできないので、
 * 画面側はこれを保持して使う。
 */
class KeyBindingResolver(private val bindings: Map<KeyAction, Set<Int>>) {
    // 同じ keyCode が複数のアクションに付いていると、ここで後勝ちになる。
    // assign() が移動元から取り除くため通常は起きないが、既定値どうしが
    // ぶつかっている場合などに備え、先に入ったものを優先する。
    private val byKeyCode: Map<Int, KeyAction> = buildMap {
        for ((action, codes) in bindings) for (code in codes) putIfAbsent(code, action)
    }

    fun actionOf(keyCode: Int): KeyAction? = byKeyCode[keyCode]

    fun keyCodesOf(action: KeyAction): Set<Int> = bindings[action] ?: action.defaultKeyCodes

    /** そのアクションに1つでもキーが割り当てられているか。UI の出し分けに使う。 */
    fun isAssigned(action: KeyAction): Boolean = keyCodesOf(action).isNotEmpty()

    companion object {
        /** 既定値だけの対応表。DataStore を読む前の初期値として使う。 */
        val DEFAULT = KeyBindingResolver(KeyAction.entries.associateWith { it.defaultKeyCodes })
    }
}
