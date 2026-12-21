package com.beeregg2001.komorebi.common

object AppStrings {
    // 初期設定・起動時
    const val SETUP_REQUIRED_TITLE = "初期設定が必要です"
    const val SETUP_REQUIRED_MESSAGE =
        "サーバーへの接続情報が設定されていません。\n設定画面から接続先を入力してください。"
    const val GO_TO_SETTINGS = "設定画面へ移動"
    const val GO_TO_SETTINGS_SHORT = "設定画面へ"
    const val CONNECTION_ERROR_TITLE = "接続エラー"
    const val CONNECTION_ERROR_MESSAGE =
        "サーバーへの接続に失敗しました。\n設定を確認するか、サーバーの状態を確認してください。"
    const val EXIT_APP = "アプリ終了"
    const val EXIT_APP_FULL = "アプリを終了する"

    // OS非対応
    const val INCOMPATIBLE_OS_TITLE = "非対応のOSバージョン"
    const val INCOMPATIBLE_OS_MESSAGE =
        "本アプリの実行には Android 8.0 (API 26) 以上が必要です。\nお使いの端末 (API %d) は現在サポートされていません。"

    // 共通ボタン
    const val BUTTON_CANCEL = "キャンセル"
    const val BUTTON_DELETE = "削除する"
    const val BUTTON_RETRY = "再読み込み"
    const val BUTTON_BACK = "戻る"
    const val BUTTON_OK = "OK"
    const val BUTTON_CONFIRM = "決定"

    // 曜日
    const val DAY_SUN = "日"
    const val DAY_MON = "月"
    const val DAY_TUE = "火"
    const val DAY_WED = "水"
    const val DAY_THU = "木"
    const val DAY_FRI = "金"
    const val DAY_SAT = "土"

    // ライブ視聴
    const val LIVE_PLAYER_ERROR_TITLE = "再生エラー"
    const val LIVE_PLAYER_INIT_ERROR = "プレイヤーの初期化に失敗しました。再試行してください。"

    // 状態監視・SSEイベント関連
    const val SSE_CONNECTING = "チューナーに接続しています..."
    const val SSE_OFFLINE = "放送が終了しました"
    const val STATUS_LOADING = "読み込み中..."
    const val ERR_TUNER_START_FAILED = "チューナーの起動に失敗しました"

    // サブメニュー項目
    const val MENU_AUDIO = "音声切替"
    const val MENU_SOURCE = "映像ソース"
    const val MENU_SUBTITLE = "字幕設定"
    const val MENU_QUALITY = "画質設定"
    const val MENU_COMMENT = "コメント表示"

    // エラー詳細メッセージ
    const val ERR_TUNER_FULL =
        "チューナーに空きがありません (503)\n他の録画や視聴が終了するのを待ってください。"
    const val ERR_CHANNEL_NOT_FOUND =
        "チャンネルが見つかりません (404)\n放送局の都合や番組改編により、現在放送されていない可能性があります。"
    const val ERR_CONNECTION_REFUSED = "接続が拒否されました"
    const val ERR_TIMEOUT = "通信がタイムアウトしました"
    const val ERR_NETWORK = "ネットワークエラーが発生しました"
    const val ERR_UNKNOWN = "不明なエラー"
    const val ERR_SERVER_HTTP = "サーバーエラー (HTTP %d)"
    const val ERR_DATA_READ = "データ読み込みエラー: %s"

    // 予約関連
    const val TOAST_RECORDING_STARTED = "録画を開始しました"
    const val TOAST_RESERVED = "予約しました"
    const val TOAST_RESERVE_UPDATED = "予約設定を更新しました"
    const val DIALOG_DELETE_RESERVE_TITLE = "予約の削除"
    const val DIALOG_DELETE_RESERVE_MESSAGE = "この予約を削除してもよろしいですか？\n%s"
    const val TOAST_RESERVE_DELETED = "予約を削除しました"
    const val TOAST_RECORDING_STOPPED = "録画を停止しました"
    const val TOAST_RECORDING_STARTING = "録画を開始します"

    // EPG予約関連画面
    const val DIALOG_EPG_RESERVE_TITLE = "EPG予約 (キーワード自動予約)"
    const val LABEL_TRACKING_KEYWORD = "追跡キーワード"
    const val LABEL_TRACKING_CRITERIA = "追跡基準 (時間絞り込み)"
    const val FORMAT_EVERY_WEEK = "毎週(%s)"
    const val BUTTON_OPEN_ADVANCED_SETTINGS = "詳細設定を開く"
    const val BUTTON_RESERVE_WITH_CONDITION = "この条件で予約"
    const val DIALOG_SELECT_HOUR_TITLE = "時を選択"
    const val DIALOG_SELECT_MINUTE_TITLE = "分を選択"
    const val DIALOG_SELECT_DAY_TITLE = "曜日を選択"

    // 詳細設定画面
    const val DIALOG_ADVANCED_SETTINGS_TITLE = "EPG予約 詳細設定"
    const val LABEL_EXCLUDE_KEYWORD = "除外キーワード"
    const val LABEL_TITLE_ONLY_SEARCH = "番組名のみを検索対象にする"
    const val LABEL_TARGET_BROADCAST = "検索対象の放送波"
    const val LABEL_FUZZY_SEARCH = "あいまい検索を有効にする"
    const val LABEL_DUPLICATE_AVOIDANCE = "重複予約の回避"
    const val LABEL_RECORD_PRIORITY = "録画優先度 (1:最低 〜 5:最高)"
    const val LABEL_EVENT_RELAY = "イベントリレー追従"
    const val LABEL_EXACT_RECORD = "ぴったり録画"
    const val BROADCAST_ALL = "全て"
    const val BROADCAST_GR = "地デジ"
    const val BROADCAST_BS = "ＢＳ"
    const val BROADCAST_CS = "ＣＳ"
    const val DUPLICATE_NONE = "しない"
    const val DUPLICATE_SAME_CHANNEL = "同じチャンネルのみ"
    const val DUPLICATE_ALL_CHANNELS = "全てのチャンネル"
    const val VALUE_YES = "する"
    const val VALUE_NO = "しない"
    const val VALUE_NONE = "なし"
    const val BUTTON_APPLY_AND_BACK = "適用して戻る"

    // 条件編集ダイアログ
    const val DIALOG_CONDITION_EDIT_TITLE = "自動予約条件の編集・削除"
    const val LABEL_ENABLE_AUTO_RESERVE = "自動予約を有効にする"
    const val BUTTON_DELETE_CONDITION = "この条件を削除"
    const val BUTTON_SAVE_CHANGES = "変更を保存"
    const val LABEL_MATCHING_RESERVES = "条件に一致する予約一覧"
    const val DIALOG_DELETE_CONFIRM_TITLE = "削除の確認"
    const val DIALOG_DELETE_CONDITION_MSG = "この自動予約条件を削除しますか？"
    const val DIALOG_DELETE_CONDITION_DESC =
        "この自動予約条件を削除しますか？\n(関連する予約もオプションで一緒に削除できます)"
    const val CHECKBOX_DELETE_RELATED_RESERVES = "関連する予約（%d件）もすべて削除する"

    // 予約リスト画面
    const val TITLE_RESERVE_LIST = "録画予約"
    const val TAB_SINGLE_RESERVE = "単発予約"
    const val TAB_AUTO_RESERVE = "自動予約 (EPG)"
    const val MSG_NO_RESERVES = "予約されている番組はありません。"
    const val MSG_NO_CONDITIONS = "自動予約の条件が登録されていません。"

    // 履歴関連
    const val TOAST_CHANNEL_HISTORY_DELETED = "チャンネル履歴を削除しました"
    const val TOAST_WATCH_HISTORY_DELETED = "視聴履歴を削除しました"

    // ライブ視聴トースト関連
    const val TOAST_DUAL_SCREEN_SWAPPED = "左右の画面を入れ替えました"
    const val TOAST_AUDIO_CHANGED = "音声: %s"
    const val TOAST_SOURCE_SWITCHED = "ソース切替"
    const val TOAST_SUBTITLE_CHANGED = "字幕: %s"
    const val TOAST_COMMENT_CHANGED = "実況: %s"
    const val TOAST_ENCODING_CHANGED = "エンコード: %s"
    const val TOAST_QUALITY_CHANGED = "画質: %s"

    // 各種状態・ラベル
    const val STATE_SHOW = "表示"
    const val STATE_HIDE = "非表示"
    const val AUDIO_MAIN = "主音声"
    const val AUDIO_SUB = "副音声"
    const val CHANNEL_TYPE_GR = "地デジ"
    const val PROGRAM_INFO_NONE = "番組情報なし"
    const val STATUS_RECORDING = "録画中"

    // 二画面関連
    const val DUAL_RIGHT_SELECTING = "チャンネル選択中..."
    const val DUAL_RIGHT_UNSELECTED = "（未選択）"

    // オーバーレイ・信号情報
    const val OVERLAY_SIGNAL_INFO = "信号情報"
    const val OVERLAY_VIDEO_RES = "映像解像度"
    const val OVERLAY_VIDEO_CODEC = "映像コーデック"
    const val OVERLAY_VIDEO_BITRATE = "映像ビットレート"
    const val OVERLAY_SYNC_FREQ = "垂直同期周波数"
    const val OVERLAY_DROP_FRAME = "ドロップフレーム"
    const val OVERLAY_AUDIO_CODEC = "音声コーデック"
    const val OVERLAY_AUDIO_CH = "音声チャンネル"
    const val OVERLAY_AUDIO_SAMPLE = "サンプリング周波数"
    const val OVERLAY_BUFFER = "バッファ残量"

    // ダイアログ関連
    const val DIALOG_MIRAKURUN_WARNING_TITLE = "ソース切り替えの確認"
    const val DIALOG_MIRAKURUN_WARNING_MSG =
        "メイン画面をMirakurunソースで再生しているときはKonomiTVソースに切り替えます。\nよろしいですか？"

    // --- 設定画面 ---
    const val SETTINGS_TITLE = "設定"
    const val SETTINGS_BACK_TO_HOME = "ホームに戻る"

    // カテゴリ名
    const val SETTINGS_CATEGORY_GENERAL = "基本設定"
    const val SETTINGS_CATEGORY_CONNECTION = "接続設定"
    const val SETTINGS_CATEGORY_PLAYBACK = "再生設定"
    const val SETTINGS_CATEGORY_HOME = "ホーム設定"
    const val SETTINGS_CATEGORY_DISPLAY = "表示設定"
    const val SETTINGS_CATEGORY_COMMENT = "コメント設定"
    const val SETTINGS_CATEGORY_LAB = "アドオン・ラボ"
    const val SETTINGS_CATEGORY_APP_INFO = "アプリ情報"

    // 基本設定
    const val SETTINGS_SECTION_DATA_MANAGEMENT = "データ管理"
    const val SETTINGS_ITEM_CLEAR_CHANNEL_HISTORY = "前回視聴したチャンネル履歴を削除"
    const val SETTINGS_ITEM_CLEAR_WATCH_HISTORY = "録画の視聴履歴を削除"
    const val SETTINGS_VALUE_DELETE = "削除"
    const val DIALOG_CLEAR_HISTORY_TITLE = "履歴の削除"
    const val DIALOG_CLEAR_CHANNEL_HISTORY_MSG = "前回視聴したチャンネルの履歴を削除しますか？"
    const val DIALOG_CLEAR_WATCH_HISTORY_MSG = "録画の視聴履歴を削除しますか？"

    // 接続設定
    const val SETTINGS_SECTION_KONOMITV = "KonomiTV"
    const val SETTINGS_SECTION_MIRAKURUN = "Mirakurun (オプション)"
    const val SETTINGS_SECTION_STREAM_SOURCE = "配信ソース設定"
    const val SETTINGS_SECTION_STREAM_PRIORITY = "優先配信設定"
    const val SETTINGS_ITEM_ADDRESS = "アドレス"
    const val SETTINGS_ITEM_PORT = "ポート番号"
    const val SETTINGS_ITEM_PREFERRED_SOURCE = "優先するソース"
    const val SETTINGS_VALUE_SOURCE_KONOMITV = "KonomiTV"
    const val SETTINGS_VALUE_SOURCE_MIRAKURUN = "Mirakurun"
    const val SETTINGS_VALUE_SOURCE_KONOMITV_FIXED = "KonomiTV (固定)"
    const val SETTINGS_VALUE_SOURCE_MIRAKURUN_PREFERRED = "Mirakurun を優先"
    const val SETTINGS_VALUE_SOURCE_KONOMITV_PREFERRED = "KonomiTV を優先"
    const val SETTINGS_VALUE_UNSET = "未設定"
    const val SETTINGS_INPUT_KONOMITV_ADDRESS = "KonomiTV アドレス"
    const val SETTINGS_INPUT_KONOMITV_PORT = "KonomiTV ポート番号"
    const val SETTINGS_INPUT_MIRAKURUN_ADDRESS = "Mirakurun IPアドレス"
    const val SETTINGS_INPUT_MIRAKURUN_PORT = "Mirakurun ポート番号"

    // Cloudflare Zero Trust 設定
    const val SETTINGS_SECTION_CLOUDFLARE = "Cloudflare Zero Trust (オプション)"
    const val SETTINGS_ITEM_CF_CLIENT_ID = "Access Client ID"
    const val SETTINGS_ITEM_CF_CLIENT_SECRET = "Access Client Secret"
    const val SETTINGS_INPUT_CF_CLIENT_ID = "Cloudflare Access Client ID"
    const val SETTINGS_INPUT_CF_CLIENT_SECRET = "Cloudflare Access Client Secret"
    const val SETTINGS_VALUE_CF_SET = "設定済み"

    // ★ 追加: リモコンキーの割り当て (項目5 段階5)
    const val SETTINGS_CATEGORY_KEY_BINDING = "リモコンキー"
    const val KEY_BINDING_SECTION_LIVE = "ライブ視聴"
    const val KEY_BINDING_SECTION_VIDEO = "録画再生"
    const val KEY_BINDING_SECTION_DIAGNOSTIC = "キーコードの確認"
    const val KEY_BINDING_RESET_ALL = "キーの割り当てをすべて既定に戻す"
    const val KEY_BINDING_RESET_ALL_TITLE = "キーの割り当てをすべて既定に戻しますか？"
    const val KEY_BINDING_RESET_ALL_MESSAGE = "お使いのリモコンに合わせて変更した割り当てが、すべて最初の状態に戻ります。"
    const val KEY_BINDING_RESET_ALL_BUTTON = "既定に戻す"
    const val KEY_BINDING_LAST_UNASSIGNED = "最後に押された未割当キー"
    const val KEY_BINDING_LAST_UNASSIGNED_NONE = "まだありません"
    const val KEY_BINDING_UNASSIGNED = "未割り当て"

    // 割り当てダイアログ
    const val KEY_BINDING_DIALOG_MESSAGE = "割り当てたいキーを押してください。"
    const val KEY_BINDING_DIALOG_HINT = "戻るキーを押すと取り消します。"
    const val KEY_BINDING_DIALOG_CURRENT = "現在の割り当て"
    const val KEY_BINDING_DIALOG_RESET = "既定に戻す"
    const val KEY_BINDING_CONFLICT_TITLE = "このキーは別の操作に使われています"
    const val KEY_BINDING_CONFLICT_MESSAGE = "「%s」に割り当てられています。こちらへ移してよろしいですか？"
    const val KEY_BINDING_CONFLICT_BUTTON = "移す"
    const val KEY_BINDING_ASSIGNED_TOAST = "「%s」に %s を割り当てました"
    const val KEY_BINDING_RESET_TOAST = "「%s」を既定に戻しました"

    // ★ 追加: 数字キーの割り当て (項目5 段階6)
    const val CH_ASSIGN_SECTION = "数字キーの割り当て"
    const val CH_ASSIGN_OPEN = "数字キーに放送局を割り当てる"
    const val CH_ASSIGN_OPEN_VALUE = "%d 件設定済み"
    const val CH_ASSIGN_OPEN_NONE = "未設定"
    const val CH_ASSIGN_TITLE = "数字キーの割り当て"
    const val CH_ASSIGN_DESCRIPTION =
        "リモコンの数字キーを押したときに選ぶ放送局を指定できます。指定していない番号は、放送局が持つリモコン番号のとおりに選局します。"
    const val CH_ASSIGN_DEFAULT = "既定 (リモコン番号のまま)"
    const val CH_ASSIGN_PICK_TITLE = "「%d」に割り当てる放送局"
    const val CH_ASSIGN_PICK_DEFAULT = "既定に戻す"
    const val CH_ASSIGN_RESET_ALL = "数字キーの割り当てをすべて既定に戻す"

    // ★ 追加: リモコンキー設定の階層化 (項目5 段階7)
    const val KEY_BINDING_PAGE_ACTIONS = "キーの割り当て"
    const val KEY_BINDING_PAGE_ACTIONS_DESC = "どのキーで何を操作するかを変更します"
    const val KEY_BINDING_PAGE_NUMBERS_DESC = "数字キーで選ぶ放送局を変更します"
    const val KEY_BINDING_PAGE_DIAGNOSTIC_DESC = "リモコンのキーコードを調べます"

    // ★ 追加: 数字キーの割り当て方 (項目5 段階7)
    const val CH_ASSIGN_MODE = "割り当て方"
    const val CH_ASSIGN_MODE_PER_TYPE = "放送波ごとに設定する"
    const val CH_ASSIGN_MODE_SHARED = "放送波を問わず1組だけ設定する"
    const val CH_ASSIGN_TYPE = "編集する放送波"
    const val CH_ASSIGN_DESCRIPTION_PER_TYPE =
        "選んだ放送波の中から、数字キーに割り当てる放送局を指定できます。テレビのチャンネル設定と同じで、いま見ている放送波の中だけで選局します。"
    const val CH_ASSIGN_DESCRIPTION_SHARED =
        "放送波を問わず、数字キーに割り当てる放送局を指定できます。地デジを見ているときでも、指定しておけばBSなどの放送局へ移れます。"
    const val CH_ASSIGN_RESET_ALL_TITLE = "数字キーの割り当てをすべて既定に戻しますか？"
    const val CH_ASSIGN_RESET_ALL_MESSAGE = "指定した放送局がすべて解除され、リモコン番号のとおりに選局するようになります。"
    const val CH_ASSIGN_DONE_TOAST = "「%d」に %s を割り当てました"
    const val CH_ASSIGN_CLEARED_TOAST = "「%d」を既定に戻しました"
    const val CH_ASSIGN_NO_CHANNEL = "チャンネルがまだ読み込まれていません"

    // ★ 追加: HTTPS の証明書検証に関する設定 (Issue #136)
    const val SETTINGS_SECTION_SECURITY = "セキュリティ"
    const val SETTINGS_ITEM_ALLOW_SELF_SIGNED = "自己署名証明書を許可する"
    const val SETTINGS_ITEM_ALLOW_SELF_SIGNED_DISABLED = "Cloudflare Access 利用中は変更できません"
    const val CERT_NOTICE_TITLE = "HTTPS接続について"
    const val CERT_NOTICE_MESSAGE = "HTTPSで接続するとき、サーバーの証明書を確認するようになりました。\n\n" +
        "KonomiTV・EDCB・EPGStation に問題なく接続できていれば、何もする必要はありません。\n\n" +
        "もし接続できない場合は、サーバーが自己署名証明書を使っている可能性があります。" +
        "設定 > セキュリティ の「自己署名証明書を許可する」をONにしてから、アプリを再起動してください。\n\n" +
        "※1.1.x までは証明書を確認せずに接続していました。"
    const val CERT_NOTICE_CONFIRM = "閉じる"
    const val CERT_CONFIRM_ON_TITLE = "自己署名証明書を許可しますか？"
    const val CERT_CONFIRM_ON_MESSAGE = "サーバーの証明書を確認せずに接続するようになります。" +
        "自己署名証明書を使っているサーバーへ接続できるようになりますが、" +
        "通信相手が本物かを確かめられなくなります。信頼できるネットワークでのみ有効にしてください。"
    const val CERT_CONFIRM_ON_BUTTON = "有効にする"

    // 設定変更を反映するための再起動の確認。
    // OkHttpClient は組み立てる時点で証明書の扱いが決まるため、作り直さないと反映されない。
    const val RESTART_CONFIRM_TITLE = "アプリを再起動しますか？"
    const val RESTART_CONFIRM_MESSAGE = "変更した設定は、アプリを再起動すると反映されます。\n\n" +
        "「あとで」を選んだ場合は、次にアプリを起動したときから反映されます。"
    const val RESTART_CONFIRM_BUTTON = "今すぐ再起動"
    const val RESTART_LATER_BUTTON = "あとで"
    const val SETTINGS_PLACEHOLDER_CF_CLIENT_ID =
        "例: xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx.access"
    const val SETTINGS_PLACEHOLDER_CF_CLIENT_SECRET =
        "例: xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"

    // 再生設定
    const val SETTINGS_SECTION_QUALITY = "画質設定"
    const val SETTINGS_ITEM_LIVE_ENCODING = "ライブ視聴エンコード"
    const val SETTINGS_ITEM_LIVE_QUALITY = "ライブ視聴画質"
    const val SETTINGS_ITEM_VIDEO_ENCODING = "録画視聴エンコード"
    const val SETTINGS_ITEM_VIDEO_QUALITY = "録画視聴画質"
    const val SETTINGS_SECTION_SUBTITLE_AUDIO = "字幕・音声設定"
    const val SETTINGS_ITEM_LIVE_SUBTITLE_DEFAULT = "ライブ視聴 デフォルト字幕"
    const val SETTINGS_ITEM_VIDEO_SUBTITLE_DEFAULT = "録画視聴 デフォルト字幕"
    const val SETTINGS_VALUE_SHOW = "表示"
    const val SETTINGS_VALUE_HIDE = "非表示"
    const val SETTINGS_SECTION_COMMENT_LAYER = "実況表示レイヤー"
    const val SETTINGS_ITEM_SUBTITLE_COMMENT_LAYER = "字幕とコメントの重なり"
    const val SETTINGS_VALUE_LAYER_COMMENT_TOP = "コメントを上に表示"
    const val SETTINGS_VALUE_LAYER_SUBTITLE_TOP = "字幕を上に表示"
    const val DIALOG_LAYER_ORDER_TITLE = "表示優先度"
    const val DIALOG_LAYER_COMMENT_TOP = "実況コメントを上に表示"
    const val DIALOG_LAYER_SUBTITLE_TOP = "字幕を上に表示"
    const val DIALOG_QUALITY_TITLE = "視聴画質"
    const val DIALOG_ENCODING_TITLE = "エンコード"

    // 音声出力設定
    const val SETTINGS_SECTION_AUDIO_OUTPUT = "音声出力"
    const val SETTINGS_ITEM_AUDIO_OUTPUT_MODE = "音声出力モード"
    const val SETTINGS_VALUE_AUDIO_DOWNMIX = "ダウンミックス"
    const val SETTINGS_VALUE_AUDIO_PASSTHROUGH = "パススルー"
    const val DIALOG_AUDIO_OUTPUT_TITLE = "音声出力モードを選択"
    const val SETTINGS_VALUE_AUDIO_DOWNMIX_DESC = "ダウンミックス (2ch固定・互換性優先)"
    const val SETTINGS_VALUE_AUDIO_PASSTHROUGH_DESC = "パススルー (多チャンネル維持)"

    // 表示設定
    const val SETTINGS_SECTION_UI_CUSTOM = "インターフェース設定"
    const val SETTINGS_ITEM_BASE_THEME = "基本テーマ"
    const val SETTINGS_VALUE_THEME_DARK = "ダークモード"
    const val SETTINGS_VALUE_THEME_LIGHT = "ライトモード"
    const val SETTINGS_SECTION_THEME = "テーマ設定"
    const val SETTINGS_ITEM_THEME_COLOR = "テーマカラー・季節"
    const val SETTINGS_ITEM_APP_THEME = "アプリのテーマ"
    const val SETTINGS_VALUE_SEASON_SPRING = "春"
    const val SETTINGS_VALUE_SEASON_SUMMER = "夏"
    const val SETTINGS_VALUE_SEASON_AUTUMN = "秋"
    const val SETTINGS_VALUE_SEASON_WINTER = "冬"
    const val SETTINGS_VALUE_SEASON_DEFAULT = "デフォルト"

    // --- テーマ設定の追加分 ---
// --- 時間連動テーマ用動的ラベル ---
    const val THEME_NAME_MORNING_KOMOREBI = "朝焼け"
    const val THEME_NAME_DAY_KOMOREBI = "木漏れ日"
    const val THEME_NAME_EVENING_KOMOREBI = "夕焼け"
    const val THEME_NAME_NIGHT_KOMOREBI = "月光"

    const val THEME_NAME_MORNING_KYLE = "朝凪のカイル"
    const val THEME_NAME_DAY_KYLE = "海辺のカイル"
    const val THEME_NAME_EVENING_KYLE = "夕凪のカイル"
    const val THEME_NAME_NIGHT_KYLE = "深海のカイル"

    const val SETTINGS_VALUE_THEME_TIME_LINKED = "時間連動テーマ"

    // ★追加: 起動時のチャンネル設定
    const val SETTINGS_ITEM_STARTUP_TAB = "起動時のデフォルトタブ"
    const val SETTINGS_ITEM_STARTUP_CHANNEL = "起動時に再生するチャンネル"
    const val SETTINGS_VALUE_STARTUP_OFF = "設定しない (タブ設定を優先)"
    const val SETTINGS_VALUE_STARTUP_LAST = "前回最後に視聴したチャンネル"
    const val DIALOG_STARTUP_CHANNEL_TITLE = "起動時のチャンネルを選択"

    const val SETTINGS_VALUE_TAB_HOME = "ホーム"
    const val SETTINGS_VALUE_TAB_LIVE = "ライブ"
    const val SETTINGS_VALUE_TAB_VIDEO = "ビデオ"
    const val SETTINGS_VALUE_TAB_EPG = "番組表"
    const val SETTINGS_VALUE_TAB_RESERVE = "録画予約"

    const val SETTINGS_SECTION_HOME_PICKUP = "ホーム画面ピックアップ設定"
    const val SETTINGS_ITEM_PICKUP_GENRE = "対象ジャンル"
    const val DIALOG_PICKUP_GENRE_TITLE = "ジャンルを選択"
    const val SETTINGS_GENRE_ANIME = "アニメ"
    const val SETTINGS_GENRE_MOVIE = "映画"
    const val SETTINGS_GENRE_DRAMA = "ドラマ"
    const val SETTINGS_GENRE_SPORTS = "スポーツ"
    const val SETTINGS_GENRE_MUSIC = "音楽"
    const val SETTINGS_GENRE_VARIETY = "バラエティ"
    const val SETTINGS_GENRE_DOCUMENTARY = "ドキュメンタリー"

    const val SETTINGS_ITEM_PICKUP_TIME = "対象時間帯"
    const val DIALOG_PICKUP_TIME_TITLE = "時間帯を選択"
    const val SETTINGS_TIME_AUTO = "自動"
    const val SETTINGS_TIME_MORNING = "朝"
    const val SETTINGS_TIME_NOON = "昼"
    const val SETTINGS_TIME_NIGHT = "夜"

    const val SETTINGS_ITEM_EXCLUDE_PAID = "有料放送を除外する"
    const val SETTINGS_VALUE_EXCLUDE_ON = "ON"
    const val SETTINGS_VALUE_EXCLUDE_OFF = "OFF"

    // 録画リスト設定
    const val SETTINGS_SECTION_RECORD_LIST = "録画リスト"
    const val SETTINGS_ITEM_DEFAULT_RECORD_VIEW = "録画一覧の初期表示形式"
    const val SETTINGS_VALUE_VIEW_LIST = "リスト形式"
    const val SETTINGS_VALUE_VIEW_GRID = "グリッド形式"

    // コメント設定
    const val SETTINGS_SECTION_COMMENT_DISPLAY = "実況表示"
    const val SETTINGS_ITEM_DEFAULT_DISPLAY = "デフォルト表示"
    const val SETTINGS_ITEM_COMMENT_SPEED = "コメントの速さ"
    const val SETTINGS_ITEM_COMMENT_SIZE = "サイズ倍率"
    const val SETTINGS_ITEM_COMMENT_OPACITY = "不透明度"
    const val SETTINGS_ITEM_COMMENT_MAX_LINES = "最大同時表示行数"
    const val SETTINGS_INPUT_COMMENT_SPEED = "実況コメントの速さ"
    const val SETTINGS_INPUT_COMMENT_SIZE = "実況フォントサイズ倍率"
    const val SETTINGS_INPUT_COMMENT_OPACITY = "実況コメント不透明度"
    const val SETTINGS_INPUT_COMMENT_MAX_LINES = "実況最大同時表示行数"

    // アドオン・ラボ
    const val SETTINGS_SECTION_EXTERNAL_INTEGRATION = "外部サービス連携 (実験的)"
    const val SETTINGS_ITEM_ANNICT = "Annict と同期する"
    const val SETTINGS_ITEM_SHOBOCAL = "しょぼいカレンダー連携"
    const val SETTINGS_VALUE_ENABLE = "有効"
    const val SETTINGS_VALUE_DISABLE = "無効"
    const val SETTINGS_SECTION_RECORD_DETAIL = "録画詳細設定"
    const val SETTINGS_ITEM_POST_COMMAND = "デフォルト録画後実行コマンド"
    const val SETTINGS_INPUT_POST_COMMAND = "録画後コマンド"

    // アプリ情報
    const val SETTINGS_ITEM_OSS_LICENSES = "オープンソースライセンス"
    const val SETTINGS_ITEM_DEVICE_CAPABILITIES = "テレビ再生能力"

    // 表示設定
    const val SETTINGS_ITEM_UI_SCALE = "UI の大きさ"
}