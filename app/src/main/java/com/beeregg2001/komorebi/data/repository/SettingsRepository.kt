package com.beeregg2001.komorebi.data

import android.content.Context
import android.util.Log
import com.beeregg2001.komorebi.common.UrlBuilder
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

// ★ 修正: キー割り当て (data/keybinding/KeyBindingRepository) も同じストアを使うため internal にした。
// 設定の一部として扱いたく、別ストアに分けると保存先が二重になる。
internal val Context.dataStore by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        val BACKEND_TYPE = stringPreferencesKey("backend_type")
        val EDCB_IP = stringPreferencesKey("edcb_ip")
        val EDCB_PORT = stringPreferencesKey("edcb_port")
        val EDCB_HTTP_PORT = stringPreferencesKey("edcb_http_port")

        val EDCB_RECORD_PLAY_METHOD = stringPreferencesKey("edcb_record_play_method")
        val EPGSTATION_IP = stringPreferencesKey("epgstation_ip")
        val EPGSTATION_PORT = stringPreferencesKey("epgstation_port")

        val KONOMI_IP = stringPreferencesKey("konomi_ip")
        val KONOMI_PORT = stringPreferencesKey("konomi_port")
        val MIRAKURUN_IP = stringPreferencesKey("mirakurun_ip")
        val MIRAKURUN_PORT = stringPreferencesKey("mirakurun_port")

        /**
         * ★ 追加: これらのキーが更新されたら局ロゴ URL の共有キャッシュを破棄する。
         * バックエンド種別と各接続先(IP/ポート)が URL の決定要素になっているため。
         */
        val LOGO_URL_AFFECTING_KEYS = setOf(
            BACKEND_TYPE,
            EDCB_IP, EDCB_PORT, EDCB_HTTP_PORT,
            EPGSTATION_IP, EPGSTATION_PORT,
            KONOMI_IP, KONOMI_PORT,
            MIRAKURUN_IP, MIRAKURUN_PORT
        )

        val PREFERRED_STREAM_SOURCE = stringPreferencesKey("preferred_stream_source")
        val COMMENT_SPEED = stringPreferencesKey("comment_speed")
        val COMMENT_FONT_SIZE = stringPreferencesKey("comment_font_size")
        val COMMENT_OPACITY = stringPreferencesKey("comment_opacity")
        val COMMENT_MAX_LINES = stringPreferencesKey("comment_max_lines")
        val COMMENT_DEFAULT_DISPLAY = stringPreferencesKey("comment_default_display")
        val LIVE_ENCODING = stringPreferencesKey("live_encoding")
        val LIVE_QUALITY = stringPreferencesKey("live_quality")
        val VIDEO_ENCODING = stringPreferencesKey("video_encoding")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val LIVE_SUBTITLE_DEFAULT = stringPreferencesKey("live_subtitle_default")
        val VIDEO_SUBTITLE_DEFAULT = stringPreferencesKey("video_subtitle_default")
        val SUBTITLE_COMMENT_LAYER = stringPreferencesKey("subtitle_comment_layer")
        val AUDIO_OUTPUT_MODE = stringPreferencesKey("audio_output_mode")

        val PLAYER_UI_MODE = stringPreferencesKey("player_ui_mode")
        val AUTO_CM_SKIP = stringPreferencesKey("auto_cm_skip")

        val LAB_ANNICT_INTEGRATION = stringPreferencesKey("lab_annict_integration")
        val LAB_SHOBOCAL_INTEGRATION = stringPreferencesKey("lab_shobocal_integration")
        val LAB_ALLOW_MIRAKURUN_DUAL = stringPreferencesKey("lab_allow_mirakurun_dual")
        val DEFAULT_POST_COMMAND = stringPreferencesKey("default_post_command")
        val POST_RECORDING_BATCH_LIST = stringPreferencesKey("post_recording_batch_list")
        val FAVORITE_BASEBALL_TEAMS = stringPreferencesKey("favorite_baseball_teams")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_API_KEY_STATUS = stringPreferencesKey("gemini_api_key_status")
        val ENABLE_AI_NORMALIZATION = stringPreferencesKey("enable_ai_normalization")

        val HOME_PICKUP_GENRE = stringPreferencesKey("home_pickup_genre")
        val EXCLUDE_PAID_BROADCASTS = stringPreferencesKey("exclude_paid_broadcasts")
        val HOME_PICKUP_TIME = stringPreferencesKey("home_pickup_time")
        val STARTUP_TAB = stringPreferencesKey("startup_tab")
        val STARTUP_CHANNEL = stringPreferencesKey("startup_channel")
        val TIME_FORMAT = stringPreferencesKey("time_format")
        val APP_THEME = stringPreferencesKey("app_theme")
        val DEFAULT_RECORD_LIST_VIEW = stringPreferencesKey("default_record_list_view")

        val RECEIVE_BETA_UPDATES = booleanPreferencesKey("receive_beta_updates")
        val HIDE_SUB_CHANNELS = booleanPreferencesKey("hide_sub_channels")

        // ★ 追加: HTTPS の証明書検証を省略するかどうか (既定は検証する)。
        // ホスト名の照合も同時に省略する。詳細は docs/design/tls_trust.md を参照。
        val ALLOW_SELF_SIGNED_CERT = booleanPreferencesKey("allow_self_signed_cert")

        // ★ 追加: 証明書検証についての初回案内を表示済みかどうか。
        // 1.1.x までは検証を常に省略していたため、更新した利用者に一度だけ知らせる。
        val CERT_NOTICE_SHOWN = booleanPreferencesKey("cert_notice_shown")

        val AVAILABLE_STREAM_QUALITIES = stringPreferencesKey("available_stream_qualities")

        // ★ 変更: 個別のSMBキーを廃止し、JSONリスト用のキーを新設
        val SMB_SERVER_LIST = stringPreferencesKey("smb_server_list")

        // ★ 追加: 番組表の設定キー
        val EPG_COLUMN_COUNT = stringPreferencesKey("epg_column_count")
        val EPG_FONT_SIZE_SCALE = stringPreferencesKey("epg_font_size_scale")

        // UI 全体の大きさ。LocalDensity の density をこの倍率で上書きすることで、
        // 文字サイズと余白を含めた UI 全体を縮小し、画面に入る情報量を増やす。
        // 値は倍率の文字列("1.0" = 標準)。1.0 未満にすると UI が小さくなる。
        val UI_SCALE = stringPreferencesKey("ui_scale")
        val EPG_VISIBLE_HOURS = stringPreferencesKey("epg_visible_hours")

        // ★ 追加: Cloudflare Zero Trust (Cloudflare Access) サービストークン
        val CF_ACCESS_CLIENT_ID = stringPreferencesKey("cf_access_client_id")
        val CF_ACCESS_CLIENT_SECRET = stringPreferencesKey("cf_access_client_secret")

        const val CF_ACCESS_CLIENT_ID_HEADER = "CF-Access-Client-Id"
        const val CF_ACCESS_CLIENT_SECRET_HEADER = "CF-Access-Client-Secret"

        // ★ 追加: トークン値からヘッダーMapを組み立てる (未設定なら空Map)
        // 保存済みの値に改行・空白が混入していても(過去の不具合や手動編集等で)
        // OkHttp の header() が不正な文字で例外を投げないよう、ここで必ず除去する
        fun buildCfAccessHeaders(clientId: String, clientSecret: String): Map<String, String> {
            val sanitizedId = clientId.replace(Regex("\\s+"), "")
            val sanitizedSecret = clientSecret.replace(Regex("\\s+"), "")
            if (sanitizedId.isBlank() || sanitizedSecret.isBlank()) return emptyMap()
            return mapOf(
                CF_ACCESS_CLIENT_ID_HEADER to sanitizedId,
                CF_ACCESS_CLIENT_SECRET_HEADER to sanitizedSecret
            )
        }
    }

    val isInitialized: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            val backend = preferences[BACKEND_TYPE] ?: "KONOMITV"
            when (backend) {
                "KONOMITV" -> {
                    val ip = preferences[KONOMI_IP]
                    !ip.isNullOrBlank() && ip != "https://192-168-xxx-xxx.local.konomi.tv"
                }

                "EDCB" -> !preferences[EDCB_IP].isNullOrBlank()
                "EPGSTATION" -> !preferences[EPGSTATION_IP].isNullOrBlank()
                "MIRAKURUN_ONLY" -> !preferences[MIRAKURUN_IP].isNullOrBlank()
                else -> false
            }
        }

    val backendType: Flow<String> = context.dataStore.data.map { it[BACKEND_TYPE] ?: "KONOMITV" }
    val edcbIp: Flow<String> = context.dataStore.data.map { it[EDCB_IP] ?: "" }
    val edcbPort: Flow<String> = context.dataStore.data.map { it[EDCB_PORT] ?: "4510" }
    val edcbHttpPort: Flow<String> = context.dataStore.data.map { it[EDCB_HTTP_PORT] ?: "5510" }
    val edcbRecordPlayMethod: Flow<String> =
        context.dataStore.data.map { it[EDCB_RECORD_PLAY_METHOD] ?: "DIRECT" }
    val epgStationIp: Flow<String> = context.dataStore.data.map { it[EPGSTATION_IP] ?: "" }
    val epgStationPort: Flow<String> = context.dataStore.data.map { it[EPGSTATION_PORT] ?: "8888" }
    val konomiIp: Flow<String> =
        context.dataStore.data.map { it[KONOMI_IP] ?: "https://192-168-xxx-xxx.local.konomi.tv" }
    val konomiPort: Flow<String> = context.dataStore.data.map { it[KONOMI_PORT] ?: "7000" }
    val mirakurunIp: Flow<String> = context.dataStore.data.map { it[MIRAKURUN_IP] ?: "" }
    val mirakurunPort: Flow<String> = context.dataStore.data.map { it[MIRAKURUN_PORT] ?: "40772" }
    val preferredStreamSource: Flow<String> =
        context.dataStore.data.map { it[PREFERRED_STREAM_SOURCE] ?: "KONOMITV" }
    val commentSpeed: Flow<String> = context.dataStore.data.map { it[COMMENT_SPEED] ?: "1.0" }
    val commentFontSize: Flow<String> =
        context.dataStore.data.map { it[COMMENT_FONT_SIZE] ?: "1.0" }
    val commentOpacity: Flow<String> = context.dataStore.data.map { it[COMMENT_OPACITY] ?: "1.0" }
    val commentMaxLines: Flow<String> = context.dataStore.data.map { it[COMMENT_MAX_LINES] ?: "0" }
    val commentDefaultDisplay: Flow<String> =
        context.dataStore.data.map { it[COMMENT_DEFAULT_DISPLAY] ?: "ON" }
    val liveEncoding: Flow<String> = context.dataStore.data.map { it[LIVE_ENCODING] ?: "h264" }
    val liveQuality: Flow<String> = context.dataStore.data.map { it[LIVE_QUALITY] ?: "1080p-60fps" }
    val videoEncoding: Flow<String> =
        context.dataStore.data.map { it[VIDEO_ENCODING] ?: "h264" }
    val videoQuality: Flow<String> =
        context.dataStore.data.map { it[VIDEO_QUALITY] ?: "1080p-60fps" }
    val liveSubtitleDefault: Flow<String> =
        context.dataStore.data.map { it[LIVE_SUBTITLE_DEFAULT] ?: "OFF" }
    val videoSubtitleDefault: Flow<String> =
        context.dataStore.data.map { it[VIDEO_SUBTITLE_DEFAULT] ?: "OFF" }
    val subtitleCommentLayer: Flow<String> =
        context.dataStore.data.map { it[SUBTITLE_COMMENT_LAYER] ?: "CommentOnTop" }
    val audioOutputMode: Flow<String> =
        context.dataStore.data.map { it[AUDIO_OUTPUT_MODE] ?: "DOWNMIX" }
    val playerUiMode: Flow<String> = context.dataStore.data.map { it[PLAYER_UI_MODE] ?: "MODERN" }
    val autoCmSkip: Flow<String> = context.dataStore.data.map { it[AUTO_CM_SKIP] ?: "OFF" }
    val labAnnictIntegration: Flow<String> =
        context.dataStore.data.map { it[LAB_ANNICT_INTEGRATION] ?: "OFF" }
    val labShobocalIntegration: Flow<String> =
        context.dataStore.data.map { it[LAB_SHOBOCAL_INTEGRATION] ?: "OFF" }
    val labAllowMirakurunDual: Flow<String> =
        context.dataStore.data.map { it[LAB_ALLOW_MIRAKURUN_DUAL] ?: "OFF" }
    val defaultPostCommand: Flow<String> =
        context.dataStore.data.map { it[DEFAULT_POST_COMMAND] ?: "" }
    val postRecordingBatchList: Flow<String> =
        context.dataStore.data.map { it[POST_RECORDING_BATCH_LIST] ?: "[]" }
    val favoriteBaseballTeams: Flow<String> =
        context.dataStore.data.map { it[FAVORITE_BASEBALL_TEAMS] ?: "[]" }
    val geminiApiKey: Flow<String> = context.dataStore.data.map { it[GEMINI_API_KEY] ?: "" }

    // ★ 追加: GeminiのAPIキーが実際に有効か検証した結果("VALID"/"INVALID"/"UNVERIFIED"/未検証時は空文字)
    val geminiApiKeyStatus: Flow<String> =
        context.dataStore.data.map { it[GEMINI_API_KEY_STATUS] ?: "" }
    val enableAiNormalization: Flow<String> =
        context.dataStore.data.map { it[ENABLE_AI_NORMALIZATION] ?: "OFF" }
    val homePickupGenre: Flow<String> =
        context.dataStore.data.map { it[HOME_PICKUP_GENRE] ?: "アニメ" }
    val excludePaidBroadcasts: Flow<String> =
        context.dataStore.data.map { it[EXCLUDE_PAID_BROADCASTS] ?: "ON" }
    val homePickupTime: Flow<String> = context.dataStore.data.map { it[HOME_PICKUP_TIME] ?: "自動" }
    val startupTab: Flow<String> = context.dataStore.data.map { it[STARTUP_TAB] ?: "ホーム" }
    val startupChannel: Flow<String> = context.dataStore.data.map { it[STARTUP_CHANNEL] ?: "OFF" }
    val timeFormat: Flow<String> = context.dataStore.data.map { it[TIME_FORMAT] ?: "24H" }
    val appTheme: Flow<String> = context.dataStore.data.map { it[APP_THEME] ?: "MONOTONE" }
    val defaultRecordListView: Flow<String> =
        context.dataStore.data.map { it[DEFAULT_RECORD_LIST_VIEW] ?: "LIST" }
    val receiveBetaUpdates: Flow<Boolean> =
        context.dataStore.data.map { it[RECEIVE_BETA_UPDATES] ?: false }
    val hideSubChannels: Flow<Boolean> =
        context.dataStore.data.map { it[HIDE_SUB_CHANNELS] ?: false }
    val allowSelfSignedCert: Flow<Boolean> =
        context.dataStore.data.map { it[ALLOW_SELF_SIGNED_CERT] ?: false }
    val certNoticeShown: Flow<Boolean> =
        context.dataStore.data.map { it[CERT_NOTICE_SHOWN] ?: false }
    val availableStreamQualities: Flow<String> =
        context.dataStore.data.map { it[AVAILABLE_STREAM_QUALITIES] ?: "" }

    // ★ 変更: SMBサーバーのJSONリストを読み出す
    val smbServerList: Flow<String> = context.dataStore.data.map { it[SMB_SERVER_LIST] ?: "[]" }

    // ★ 追加: 番組表設定の読み込み (デフォルト: 7ch, 等倍サイズ)
    val epgColumnCount: Flow<String> = context.dataStore.data.map { it[EPG_COLUMN_COUNT] ?: "7" }
    val epgFontSizeScale: Flow<String> = context.dataStore.data.map { it[EPG_FONT_SIZE_SCALE] ?: "1.0" }
    val uiScale: Flow<String> = context.dataStore.data.map { it[UI_SCALE] ?: "1.0" }
    val epgVisibleHours: Flow<String> = context.dataStore.data.map { it[EPG_VISIBLE_HOURS] ?: "6" }

    // ★ 追加: Cloudflare Zero Trust サービストークンのFlow
    val cfAccessClientId: Flow<String> =
        context.dataStore.data.map { it[CF_ACCESS_CLIENT_ID] ?: "" }
    val cfAccessClientSecret: Flow<String> =
        context.dataStore.data.map { it[CF_ACCESS_CLIENT_SECRET] ?: "" }

    suspend fun saveString(
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String
    ) {
        context.dataStore.edit { settings -> settings[key] = value }
        // ★ 最適化に伴う整合性維持: 接続先が変わると局ロゴ URL も変わるため、
        //   共有 URL キャッシュを破棄して古い URL を返さないようにする。
        if (key in LOGO_URL_AFFECTING_KEYS) {
            ChannelLogoUrlCache.clear()
            // ★ 追加: 接続先が変われば KonomiTV の Original画質(ライブ)対応状況も
            //   変わりうるため、旧接続先で確認した「非対応」判定を持ち越さない
            KonomiOriginalQualityGate.reset()
        }
    }

    suspend fun saveBoolean(
        key: androidx.datastore.preferences.core.Preferences.Key<Boolean>,
        value: Boolean
    ) {
        context.dataStore.edit { settings -> settings[key] = value }
    }

    suspend fun getStreamSourceUrl(source: com.beeregg2001.komorebi.data.model.StreamSource): String {
        val prefs = context.dataStore.data.first()
        var ip = ""
        var port = ""
        when (source) {
            com.beeregg2001.komorebi.data.model.StreamSource.KONOMITV -> {
                ip = prefs[KONOMI_IP] ?: ""
                port = prefs[KONOMI_PORT] ?: "7000"
            }

            com.beeregg2001.komorebi.data.model.StreamSource.MIRAKURUN -> {
                ip = prefs[MIRAKURUN_IP] ?: ""
                port = prefs[MIRAKURUN_PORT] ?: "40772"
            }

            com.beeregg2001.komorebi.data.model.StreamSource.EDCB -> {
                ip = prefs[EDCB_IP] ?: ""
                port = prefs[EDCB_PORT] ?: "4510"
            }

            com.beeregg2001.komorebi.data.model.StreamSource.EPGSTATION -> {
                ip = prefs[EPGSTATION_IP] ?: ""
                port = prefs[EPGSTATION_PORT] ?: "8888"
            }
        }
        if (!ip.startsWith("http://") && !ip.startsWith("https://")) {
            ip = "http://$ip"
        }
        return "$ip:$port"
    }

    // ★ 修正: 以前は素朴な文字列連結("$ip:$port"等)で組み立てており、
    // スキーム付きURL・末尾スラッシュ付き・ポート込みURLを入力すると不正なURL
    // (例: "https://example.com/:5510"、ポート重複、パスへのポート混入)になっていた。
    // EPGStation側は既にUrlBuilder.formatBaseUrl()でこれらを正しく処理しているため、
    // EDCBも同じ関数に統一する(SSL自動判定のヒューリスティックはそのまま維持)。
    suspend fun getEdcbFullUrl(): String {
        val prefs = context.dataStore.data.first()
        val ip = prefs[EDCB_IP] ?: ""
        val port = prefs[EDCB_HTTP_PORT] ?: "5510"
        if (ip.isBlank()) return ""

        val isSsl = port == "5511" || port.endsWith("s")
        val defaultProtocol = if (isSsl) "https" else "http"

        return UrlBuilder.formatBaseUrl(ip, port, defaultProtocol)
    }

    suspend fun getEpgStationFullUrl(): String {
        val prefs = context.dataStore.data.first()
        val ip = prefs[EPGSTATION_IP] ?: ""
        val port = prefs[EPGSTATION_PORT] ?: "8888"
        if (ip.isBlank()) return ""
        return UrlBuilder.formatBaseUrl(ip, port, "http")
    }

    // ★ 追加: 証明書検証を省略するかどうかを同期的に取得する。
    // OkHttpClient は組み立てる時点で SSLSocketFactory を決める必要があり、
    // Hilt の @Provides は suspend にできないため NetworkModule から runBlocking で呼ばれる。
    // 設定を変えても OkHttpClient は @Singleton のため作り直されない (アプリの再起動が要る)。
    suspend fun getAllowSelfSignedCert(): Boolean =
        context.dataStore.data.first()[ALLOW_SELF_SIGNED_CERT] ?: false

    // ★ 追加: Cloudflare Access サービストークンをヘッダーMapとして取得 (未設定なら空Map)
    suspend fun getCfAccessHeaders(): Map<String, String> {
        val prefs = context.dataStore.data.first()
        return buildCfAccessHeaders(
            prefs[CF_ACCESS_CLIENT_ID] ?: "",
            prefs[CF_ACCESS_CLIENT_SECRET] ?: ""
        )
    }

    // ★ 追加: Mirakurun のベースURLを取得 (未設定なら null)
    suspend fun getMirakurunBaseUrl(): String? {
        val prefs = context.dataStore.data.first()
        var ip = prefs[MIRAKURUN_IP] ?: ""
        if (ip.isBlank()) return null
        val port = prefs[MIRAKURUN_PORT] ?: "40772"
        if (!ip.startsWith("http://") && !ip.startsWith("https://")) {
            ip = "http://$ip"
        }
        return "$ip:$port"
    }

    suspend fun getStartupTabOnce(): String {
        val prefs = context.dataStore.data.first()
        return prefs[STARTUP_TAB] ?: "ホーム"
    }

    suspend fun getBackendConfig(source: com.beeregg2001.komorebi.data.model.StreamSource): com.beeregg2001.komorebi.data.model.BackendConfig {
        val prefs = context.dataStore.data.first()
        return when (source) {
            com.beeregg2001.komorebi.data.model.StreamSource.KONOMITV -> com.beeregg2001.komorebi.data.model.BackendConfig.KonomiTv(
                ip = prefs[KONOMI_IP] ?: "", port = prefs[KONOMI_PORT] ?: "7000"
            )

            com.beeregg2001.komorebi.data.model.StreamSource.MIRAKURUN -> com.beeregg2001.komorebi.data.model.BackendConfig.Mirakurun(
                ip = prefs[MIRAKURUN_IP] ?: "", port = prefs[MIRAKURUN_PORT] ?: "40772"
            )

            com.beeregg2001.komorebi.data.model.StreamSource.EDCB -> com.beeregg2001.komorebi.data.model.BackendConfig.Edcb(
                ip = prefs[EDCB_IP] ?: "", port = prefs[EDCB_PORT] ?: "4510"
            )

            com.beeregg2001.komorebi.data.model.StreamSource.EPGSTATION -> com.beeregg2001.komorebi.data.model.BackendConfig.EpgStation(
                ip = prefs[EPGSTATION_IP] ?: "", port = prefs[EPGSTATION_PORT] ?: "8888"
            )
        }
    }
}
