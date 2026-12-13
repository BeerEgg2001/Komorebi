# HTTPS 証明書の扱いと `trustAllCerts` の経緯

## この文書の位置づけ

Komorebi が HTTPS 接続時に**すべての証明書を無条件で信頼している**理由と、その見直し方針を記録する。

コードを読むだけでは「なぜ検証を無効化しているのか」が分からず、同じ調査を繰り返すことになるため残す。発端は Issue #136（自己署名証明書の KonomiTV でストリームに接続できない）。

**2026-12-13 時点で実装済み (PR #147)。** 実機での最終確認待ち。

## 現状 (実装後)

「自己署名証明書を許可する」設定 (設定 > セキュリティ、既定 OFF) で切り替える。API もストリームも OkHttp 系統を通るため、**両者の検証方法が一致する**。

| トグル | API | ストリーム |
|---|---|---|
| OFF (既定) | 検証あり | 検証あり |
| ON | 無検証 (ホスト名の照合も省略) | 無検証 (同上) |

Cloudflare Access が設定されている場合は設定画面で**切り替えられないようにしている**。サービストークンは認証情報であり、証明書を検証しない経路で送らせないため。

## 実装前の状態

API とストリームで**証明書の検証方法が異なっていた**。

| 経路 | 実装 | 証明書の検証 |
|---|---|---|
| API（番組表・チャンネル一覧など） | Retrofit ＋ OkHttp | **無効化**（`NetworkModule.kt` の `trustAllClient()` と `provideOkHttpClient()`） |
| ストリーム再生 | Media3 の `DefaultHttpDataSource`（`LivePlayerViewModel.kt` 3箇所、`VideoPlayerManager.kt` 1箇所） | **有効**（`network_security_config.xml` に従う） |

`DefaultHttpDataSource` は内部で `HttpURLConnection` を使うため、**OkHttp の設定を一切参照しない**。これが Issue #136 の症状（API は通るのにストリームだけ失敗する）の原因。

`NetworkModule.kt` では次の2つを設定している。

- `sslSocketFactory(...)` に全証明書を信頼する `X509TrustManager` を渡す
- `hostnameVerifier { _, _ -> true }` でホスト名の照合も無効化

## `trustAllCerts` が入った経緯

### 2026-02-11 `d5c40a2` — 導入

コミットの差分にコメントが残っている。

```kotlin
// 1. すべての証明書を無条件で信頼するTrustManagerを作成（FireOS 9のルート証明書問題回避用）
```

**Fire TV 端末で KonomiTV の初期状態のサーバーへ接続できなかった**ため、回避策として導入された。なお「FireOS 9」と書かれているが、実際は **Android 9 ベースの Fire OS 7**（Fire TV Stick 4K Max 第1世代）。

### なぜ接続できなかったか

KonomiTV は**自己署名証明書を使っていない**。Readme に次の記述がある。

> KonomiTV では、過去に例のない非常に特殊な仕組みを使い、プライベートネットワーク上の Web サービスにも関わらず自己署名証明書のインストールなしで HTTPS でアクセスできるようにしました。具体的には、**Let's Encrypt の DNS 認証 / ワイルドカード証明書**・ワイルドカード DNS・Keyless SSL の3つの技術を組み合わせています。

`https://192-168-1-11.local.konomi.tv:7000/` という形式の URL でアクセスする仕組み（[tsukumijima/Akebi](https://github.com/tsukumijima/Akebi)）で、証明書は **Let's Encrypt が発行した `*.local.konomi.tv` のワイルドカード証明書**。

**Let's Encrypt のルート証明書は ISRG Root X1。** 2026-02 時点の Komorebi には ISRG Root X1 を補完する仕組みがなく、端末の証明書ストアにこれが無い（あるいは信頼されていない）ために検証が失敗していたと考えられる。

### 2026-08-17 `54cba80` — 正攻法の対策が入る

```
fix: Android 7.0向けの起動互換性と証明書対応を改善
・GTS Root R4とISRG Root X1を追加し、全HTTPS通信で古い端末の証明書検証を補完
・Android 7.0/API 24とFire TV Stick 4K第1世代を最低対応環境としてREADMEに反映
```

`app/src/main/res/xml/network_security_config.xml` に CA を追加した。

```xml
<base-config cleartextTrafficPermitted="true">
    <trust-anchors>
        <certificates src="system" />
        <certificates src="@raw/gts_root_r4" />
        <certificates src="@raw/isrg_root_x1" />
    </trust-anchors>
</base-config>
```

**これは `trustAllCerts` が回避していた問題そのものへの正攻法の対策**。ISRG Root X1 を明示的に信頼アンカーへ加えている。

**したがって `trustAllCerts` は既に不要になっていた。**

### 2026-12-13 — Fire TV で確認

`trustAllCerts` と `hostnameVerifier` の適用を外しただけのデバッグビルドを **Fire TV Stick 4K Max 第1世代 (Fire OS 7 / Android 9)** で動かし、**一覧の取得もライブ視聴も問題なくできることを確認した。** ISRG Root X1 / GTS Root R4 の補完で足りている。

これにより既定を OFF (検証する) にできると判断した。

## 問題点

### 1. Cloudflare Access のトークンを無検証の経路で送っている

`CloudflareAccessInterceptor` が `CF-Access-Client-Id` / `CF-Access-Client-Secret` を付与するが、この OkHttp は証明書を検証しない。**中間者が偽の証明書を提示すればサービストークンを取得できる。**

しかも Cloudflare Access を使う構成は **WAN 経由が前提**であり、「LAN 内だから盗聴のリスクが低い」という前提が成立しない。

### 2. 皮肉な非対称

無検証なのは**トークンを送る API 側**で、検証しているのはストリーム側。守るべき側が守られていない。

## 実装内容 (PR #147)

### 1. ストリームも OkHttp を通す

`LivePlayerViewModel` の3箇所 (HLS / EDCB HLS / それ以外) と `VideoPlayerManager` の1箇所を `OkHttpDataSource` へ差し替えた。`media3-datasource-okhttp` は `local_repo` にパッチ版 (`1.7.1-komorebi`) が存在する。

**特に重要なのが「それ以外」の経路。** 従来は Cloudflare Access のヘッダーがある場合だけ独自の DataSource を組み立て、**無い場合は `DefaultMediaSourceFactory(uiContext)` に任せていた**。これは内部で `DefaultHttpDataSource` を使うため、まさに Issue #136 の条件 (Cloudflare なし・KonomiTV・HTTPS) に該当していた。ヘッダーの有無によらず `OkHttpDataSource` を通すよう一本化した。

二画面は `startPlayback` がメイン画面と共通のため同時に直る。

### 2. ストリーム専用の OkHttpClient (`@StreamClient`)

**既定の `OkHttpClient` は流用できない。** あちらの Interceptor がリクエストの scheme/host/port/path を KonomiTV のベース URL へ書き換えるため、完成形の URL を渡すストリームに使うと **Mirakurun や EDCB のストリームが壊れる**。

証明書検証の設定と Cloudflare Access ヘッダの Interceptor だけを共有し、**URL には触れない**クライアントを別に用意した。タイムアウトは従来 `VideoPlayerManager` が指定していた 90 秒に合わせている。

Composable から受け取るため `di/OkHttpEntryPoint.kt` を追加した。録画再生の DataSource は `rememberManagedExoPlayer` の中で組み立てており、ViewModel ではないので `hiltViewModel()` では受け取れない。

### 3. Cloudflare Access のヘッダ付与は変更していない

ストリーム側は `setDefaultRequestProperties(cfAccessHeaders)` で手動付与している。`OkHttpDataSource` にすると `CloudflareAccessInterceptor` も効くようになるが、**Interceptor は `header(name, value)` を使っており同名ヘッダを上書きする** (`addHeader()` ではない) ため、同じ値で上書きされるだけで重複しない。

**手動付与はそのまま残した。** Cloudflare Access の実環境で検証できないため、動作が変わる変更を入れない。`setDefaultRequestProperties` は接続先を問わず付与する一方 Interceptor はホストを限定するので、両方あることでむしろ堅い。整理は検証できる環境が整ってから。

なお `VideoPlayerManager` も `setDefaultRequestProperties(cfAccessHeaders)` を持っており、録画再生で Cloudflare Access ヘッダが付与されないという問題は**存在しなかった**。

### 4. 設定と UI

- `SettingsRepository` に `ALLOW_SELF_SIGNED_CERT` (既定 false) と `CERT_NOTICE_SHOWN` を追加
- 設定 > 接続設定 の末尾に「セキュリティ」セクションを新設
- **ON にするときだけ確認ダイアログを挟む。** OFF に戻すのは安全側への変更なので確認しない
- 保存後に再起動を促す。**保存の完了を待ってから**再起動する (`withContext` で待つ)。DataStore への書き込み中にプロセスを終えると変更が失われる
- 再起動処理は `common/AppRestart.kt` に切り出した。セットアップウィザードからも使う見込みがあるため

### 5. 初回案内

1.1.x までは検証を省略していたため、更新した利用者へ一度だけ案内を表示する (初期設定が完了している場合のみ)。

## 実装中に見つかった落とし穴

### `getLaunchIntentForPackage()` は Android TV では null を返す

再起動処理の最初の実装は次のようになっていた。

```kotlin
val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
```

**このアプリは `LEANBACK_LAUNCHER` しか宣言しておらず、`LAUNCHER` カテゴリを持たない** (`dumpsys package` で確認)。`getLaunchIntentForPackage()` は `LAUNCHER` を探すため null を返し、`?: return` で黙って何もせず戻っていた。

```kotlin
// 修正後
val intent = pm.getLeanbackLaunchIntentForPackage(context.packageName)
    ?: pm.getLaunchIntentForPackage(context.packageName)
    ?: return
```

同じ理由で、**`adb shell monkey -p <pkg> -c android.intent.category.LAUNCHER` でもこのアプリは起動できない**。検証時は `am start -n <pkg>/<activity>` を使う。

### `ConfirmClear` の確定ボタンはタイトル文字列で出し分けられていた

```kotlin
if (state.title.contains("警告")) "有効にする" else "削除"
```

削除と無関係な確認に流用すると「キャンセル・削除」という意味の通らない選択肢になる。確定ボタンと取り消しボタンの文言を呼び出し側から指定できるようにし、未指定なら従来どおりにフォールバックさせた。

## 検証結果 (2026-12-13)

### ① 自己署名証明書のサーバー (エミュレータ)

`openssl` で CN=127.0.0.1 の自己署名証明書を作り、`adb reverse` でエミュレータの 127.0.0.1:7000 をホストの HTTPS スタブサーバーへ転送して確認した。

| 設定 | 結果 |
|---|---|
| OFF (既定) | `SSLHandshakeException: Trust anchor for certification path not found` — **拒否** |
| ON | `404 Not Found` (スタブサーバーの応答) — **TLS 成立** |

### ② 通常の KonomiTV (エミュレータ、VPN 経由)

接続先は `https://192-168-100-125.local.konomi.tv:7000` (Akebi 形式)。**OFF のまま** API・チャンネルロゴ・ライブ視聴がすべて正常に動作し、TLS 関連エラーと再生エラーはいずれも 0 件だった。

### ③ Fire TV Stick 4K Max 第1世代

`trustAllCerts` を外したビルドで一覧取得とライブ視聴を確認済み (前述)。

## 設定変更の反映タイミング

`provideOkHttpClient` は `@Singleton` なので、**設定を変更してもアプリを再起動するまで反映されない**。動的に差し替えるには接続プールや Interceptor の再構成が必要で影響範囲が広い。

そのため設定変更後に**その場で再起動できる**ようにした (`common/AppRestart.kt`)。「あとで」を選んだ場合は次回起動時から反映される。

## セットアップウィザードに含めるか

含めない方針。この設定は**本来ほとんどの利用者が触る必要がない**（KonomiTV の初期状態は Akebi による正規の証明書を使う）。ウィザードに出すと意味が分からないまま有効にしてしまう恐れがある。

**接続に失敗したときの案内として提示する**のが適切。詳細は [setup_wizard.md](setup_wizard.md) を参照。

## 未確認事項

- **Issue #136 の報告者の環境で実際に解消するか。** 報告には「初期状態でセットアップされるものから何も変更していない」とあるが、接続先が `https://ローカルIP:7000` と書かれており、**Akebi の `local.konomi.tv` 形式を使っていない**可能性がある。その場合、証明書は Let's Encrypt の正規のものだが `*.local.konomi.tv` と IP が一致せず、**ホスト名の照合で弾かれている**ことになる (従来は `hostnameVerifier { _, _ -> true }` で照合を無効化していたため API だけ通っていた)。今回の実装は検証とホスト名の照合を両方省略するのでどちらのケースでも解消する見込みだが、原因の特定には回答が要る。2026-12-13 に Issue で接続先の URL 形式を確認済み (回答待ち)
- **Cloudflare Access 経由での動作。** 実環境がないため検証できていない。ヘッダ付与のコードは変更していないので挙動は変わらない想定
- **既定 OFF による既存利用者への影響。** Fire TV・エミュレータとも OFF で問題なかったが、他の端末や構成での確認は取れていない

## 関連する軽微な問題 (未対応)

設定画面の末尾項目から下キーを押すと、サイドバーへフォーカスが飛ぶ。末尾項目に `down` を設定していないため、Compose の既定の探索でサイドバーの「ホームに戻る」に着地する。今回追加した項目に限らず以前からの挙動で、実害は小さい。項目4 (UI 刷新) か項目12 (フォーカス管理) で扱う。詳細は [focus_management.md](focus_management.md) を参照。

## 参考

- Issue #136 / PR #147
- `d5c40a2`（2026-02-11）— `trustAllCerts` 導入
- `54cba80`（2026-08-17）— ISRG Root X1 / GTS Root R4 の追加
- KonomiTV Readme — `https://aa-bb-cc-dd.local.konomi.tv:7000/` の URL について
- https://github.com/tsukumijima/Akebi — Akebi の技術解説
- 調査日: 2026-12-12
