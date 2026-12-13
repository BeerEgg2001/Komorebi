# セットアップウィザードの導入検討

## この文書の位置づけ

初期設定を対話形式で案内する「セットアップウィザード」を Komorebi に導入するかどうか、導入するとしてどう実装するかを検討した記録。

きっかけは、フォーク版 [yyya-nico/Komorebi](https://github.com/yyya-nico/Komorebi) にセットアップウィザードが実装されていたこと。2026-12-12 時点でフォーク側の実装を読み、取り込み方針を検討した。

**本文書は調査と方針の記録であり、実装はまだ行っていない。** 作者への連絡は済んでおり、返答待ちの状態。

## 背景: なぜ必要か

設定項目が増え続けている。

- バックエンドが3種類（KonomiTV / EDCB / EPGStation）あり、どれを選ぶかで必要な入力項目が変わる
- ライブ視聴と録画再生で別のソースを指定できる
- SMB（ファイルライブラリ）、Cloudflare Access、ニコニコ実況など任意の項目が多い
- Issue #136 の対応で「自己署名証明書を許可する」が加わる予定（後述）

初回起動時に何をどこまで入力すればよいかが分かりにくく、設定画面を一覧で見せるだけでは初見の利用者に優しくない。

## フォーク版の実装内容

### 規模

分岐元は `main` の `6f20e8b`（2026-11-07、PR #137 のマージ時点）。そこから18コミット、`app/` 配下で **+1,562 / -391 行**。

新規追加されたファイルは7本。

| ファイル | 行数 | 役割 |
|---|---|---|
| `ui/setting/SetupWizardScreen.kt` | 323 | ウィザードの画面 |
| `viewmodel/SetupViewModel.kt` | 305 | ステップ遷移・入力保持・保存 |
| `ui/setting/ConnectionEditorDialog.kt` | 173 | 接続先の編集ダイアログ |
| `ui/setting/CommentSliderDialog.kt` | 163 | コメント設定（ウィザードとは独立した改善） |
| `data/repository/SetupConnection.kt` | 64 | ウィザードが扱う接続情報 |
| `data/repository/ConnectionAddress.kt` | 51 | アドレスの検証・正規化 |
| `data/repository/KonomiConnection.kt` | 47 | KonomiTV の接続情報 |

既存ファイルの変更は15本。主なものは `SettingsRepository`（+178）、`SettingContents`（±155）、`SettingScreen`（±146）、`SettingsViewModel`（-104）。

### ステップ構成

`SetupPage` という enum で定義されている。`step` は画面に表示する番号、`isChoice` は選択肢だけのページかどうかを表す。

| ステップ | 画面 | 種別 |
|---|---|---|
| 1 | Komorebiへようこそ | 説明 |
| 2 | どのシステムをメインにしますか？ | 選択 |
| 3 | 接続先を入力してください | 入力 |
| 4 | どのソースを優先しますか？ | 選択 |
| 5 | 接続先を入力してください | 入力 |
| 6 | ファイルライブラリを利用しますか？ | 選択 |
| 6 | ファイルライブラリを追加 | 入力 |
| 7 | Cloudflare Access を利用しますか？ | 選択 |
| 7 | Cloudflare Zero Trust | 入力 |

任意の項目（6・7）は「利用しますか？」の選択ページと入力ページが対になっており、**同じ step 番号を共有している**。利用しない場合は入力ページを飛ばすため、表示上の番号が飛ばない。素直な作りで、この考え方はそのまま使える。

### 分岐と前進・後退

`advance()` が前進、`back()` が後退を担う。基本は `SetupPage.entries` の順序をたどるが、条件分岐がある。

- **Mirakurun をメインにした場合**、ソース選択（4・5）を飛ばして 6 へ進む
- 後退時も対称に扱われており、`FILE_LIBRARY_CHOICE` からは Mirakurun なら 3 へ、それ以外は 5 へ戻る

enum の `ordinal` に依存した遷移になっているため、**ステップを増やすと前後関係が暗黙に変わる**点は注意が必要（後述の検討事項）。

### 入力の検証

`ConnectionAddress` が検証と正規化を一手に引き受けている。設計として参考になる部分。

- `isIpv4()` — オクテット単位で範囲を確認
- `usesHostName()` — IPv4 でなければホスト名とみなす
- `validationError(host, manual, allowUrl)` — 文脈に応じて検証を変える。手動入力でなければ IPv4 のみ許可し、SMB（`allowUrl = false`）はホスト名の後ろに共有名やサブディレクトリが付くことを考慮する
- `hostForSmb()` — IPv6 を角括弧で囲むなど、SMB 用に整える
- `isValidPort()` — 1〜65535

**エラーメッセージが日本語で具体的**（「有効なIPv4アドレスを入力してください。」など）。この文言はそのまま使える。

### 初回判定と再実行

- `SetupRoute`（`LOADING` / `WIZARD` / `HOME` / `READ_ERROR`）で起動時の行き先を決める
- `SettingsRepository.needsInitialSetup()` を新設し、未設定ならウィザードへ
- 設定画面から「はじめての設定」として**再度開ける**（コミット `1c0e82a`）。再開時は既存の設定を読み込む（`984851e`）
- 読み込み失敗時に `READ_ERROR` へ落とす経路がある

初回だけで終わらせず、やり直せるようにしてあるのは良い判断。

## 評価

取り込む価値は高い。特に次の3点。

1. **ステップ構成と文言** — 日本語の問いかけが自然で、選択肢と入力が整理されている。ここが最も価値がある
2. **`ConnectionAddress` による検証の切り出し** — 現在 `SettingsViewModel` に散っている検証を1箇所へ集められる。`SettingsViewModel` が -104 行になっているのはこの効果
3. **任意項目を選択ページと対にする構成** — 項目が増えても破綻しにくい

## そのまま移植できない理由

**フォークが変更した15ファイルのうち、12ファイルが `features/1.2.0-beta` 側でも変更されている。**

| ファイル | 1.2.0 側の変更 |
|---|---|
| `ui/setting/SettingScreen.kt` | 7コミット |
| `viewmodel/LivePlayerViewModel.kt` | 5コミット |
| `ui/main/MainRootScreen.kt` | 4コミット |
| `ui/setting/SettingContents.kt` | 4コミット |
| `viewmodel/SettingsViewModel.kt` | 4コミット |
| `MainActivity.kt` / `ui/components/ExitDialog.kt` / `ui/components/InputDialog.kt` / `ui/main/MainRootBackground.kt` / `ui/setting/SettingComponents.kt` / `data/repository/SettingsRepository.kt` | 各2コミット |
| `app/build.gradle.kts` | 1コミット |

フォークは **PR #130〜#139 のフォーカス管理の全面見直しを含まない時点から分岐している**。この期間に行った変更は以下で、フォーク側はそれ以前の作法で書かれている。

- 素の `requestFocus()` を `safeRequestFocus` / `requestFocusWhenReady` へ統一（19ファイル72箇所）
- オーバーレイの手法統一（`BackHandler` ＋ 要素自身の `focusProperties` で `canFocus = false` ＋ `onEnter { cancelFocusChange() }`）
- `ExitDialog` の作り直し

実際、フォーク側は `ExitDialog.kt` を**削除**している（`-49`、コミット `5225512`）が、こちらは PR #135 で手を入れた箇所。機械的にマージすると積み上げた修正が巻き戻る。

詳細は [focus_management.md](focus_management.md) を参照。

## 取り込み方針

**設計を参考にし、実装は 1.2.0 の作法で書き直す。**

| | 扱い |
|---|---|
| ステップ構成・文言・分岐の考え方 | **そのまま採用** |
| `ConnectionAddress` の検証ロジック | **ほぼそのまま採用**（独立した object なので衝突しない） |
| `SetupConnection` / `KonomiConnection` の型 | **採用**。ただし 1.2.0 の `SettingsRepository` に合わせて調整 |
| `SetupWizardScreen` / `SetupViewModel` | **書き直す**。フォーカス処理を 1.2.0 の作法へ |
| `ConnectionEditorDialog` | **書き直す**。オーバーレイの手法統一に従う |
| `CommentSliderDialog` | **別途判断**。ウィザードとは独立した改善 |

## 実装時の検討事項

### 1. ステップ遷移を `ordinal` に依存させるか

フォークは `SetupPage.entries[page.ordinal ± 1]` で前後に移動している。簡潔だが、**ステップを増やしたときに enum の宣言順が遷移の仕様になる**。今後 Issue #136 の証明書設定などを足すなら、遷移を明示的に書く（各ページが次と前を返す）方が安全かもしれない。

ただし現状9ページで分岐も2箇所なので、過剰設計を避けて `ordinal` 方式を踏襲する判断もありうる。**実装時に決める。**

### 2. 設定変更後の再起動を跨いで入力途中の内容を保持するか

Issue #136 の対応で、通信まわりの設定を変えたあと**その場でアプリを再起動できる**ようにした (`common/AppRestart.kt`)。ウィザードの中で同種の設定を変える場合、再起動を挟むと Compose の状態は失われる。

フォークには `SetupViewModel.loadSavedDraft()` があり、「設定ウィザードを再度開く際、既存の設定を読み込む」というコミット (`984851e`) が入っている。**下書きを保存して復帰する発想は既に実装されている**ので、これを拡張すれば再起動を跨いで途中から再開できる。

なお `restartApp()` は Android TV 向けに `getLeanbackLaunchIntentForPackage()` を使う必要がある (`getLaunchIntentForPackage()` は `LAUNCHER` カテゴリを探すため null を返す)。詳細は [tls_trust.md](tls_trust.md) を参照。

### 3. Issue #136 の証明書オプションをウィザードに含めるか

Issue #136（自己署名証明書の KonomiTV でストリームに接続できない）の対応として「自己署名証明書を許可する」設定を追加する予定。ウィザードは接続設定を扱うため、**ここに含めるのが自然に見える**。

一方で、この設定は**本来ほとんどの利用者が触る必要がない**（KonomiTV の初期状態は Akebi による正規の証明書を使うため）。ウィザードに出すと、意味が分からないまま有効にしてしまう恐れがある。

**方針案**: ウィザードには出さず、接続に失敗したときの案内として提示する。詳細は [tls_trust.md](tls_trust.md) を参照。

### 4. 設定画面の刷新と同時に行うか

`SettingComponents.kt`（1,409行）と `SettingContents.kt`（1,369行）は 1ファイルあたりの行数が最大で、キー処理の最多箇所（9箇所）でもある。ウィザードを入れるなら設定画面の刷新とセットで考えるのが合理的。

次版タスクの項目4（UI 刷新）の一部として扱うのが自然。詳細は [../planning/next_version_backlog.md](../planning/next_version_backlog.md) を参照。

### 5. 既存利用者への影響

`needsInitialSetup()` が未設定を判定するため、既存利用者にはウィザードが出ない想定。ただし**判定条件を誤ると既存利用者にウィザードが出る**ので、実装時に確認が必要。

## 未確認事項

- フォーク作者からの返答（2026-12-12 時点で連絡済み・返答待ち）
- フォーク側の `SettingsRepository` の変更（+178行）の内容。ウィザードのための追加か、他の変更も含むか
- `CommentSliderDialog` がウィザードと独立しているか（ファイル単位では独立しているが、`SettingContents` の変更と絡む可能性）
- JDK 25 / Gradle 9.9.2 への更新（コミット `78ff7c0`）がフォーク固有の都合か、取り込むべき変更か

## 参考

- フォーク: https://github.com/yyya-nico/Komorebi
- 分岐元: `6f20e8b`（2026-11-07）
- 調査日: 2026-12-12
