# HTTPS 証明書の扱いと `trustAllCerts` の経緯

## この文書の位置づけ

Komorebi が HTTPS 接続時に**すべての証明書を無条件で信頼している**理由と、その見直し方針を記録する。

コードを読むだけでは「なぜ検証を無効化しているのか」が分からず、同じ調査を繰り返すことになるため残す。発端は Issue #136（自己署名証明書の KonomiTV でストリームに接続できない）。

**2026-12-12 時点で調査は完了、実装は未着手。** Fire TV での検証待ち。

## 現状

API とストリームで**証明書の検証方法が異なる**。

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

**したがって `trustAllCerts` は既に不要になっている可能性が高い。** ただし未検証。

## 問題点

### 1. Cloudflare Access のトークンを無検証の経路で送っている

`CloudflareAccessInterceptor` が `CF-Access-Client-Id` / `CF-Access-Client-Secret` を付与するが、この OkHttp は証明書を検証しない。**中間者が偽の証明書を提示すればサービストークンを取得できる。**

しかも Cloudflare Access を使う構成は **WAN 経由が前提**であり、「LAN 内だから盗聴のリスクが低い」という前提が成立しない。

### 2. 皮肉な非対称

無検証なのは**トークンを送る API 側**で、検証しているのはストリーム側。守るべき側が守られていない。

## 対応方針

**「自己署名証明書を許可する」設定を追加し、ストリーム側も OkHttp 経由に統一する。**

| トグル | API（OkHttp） | ストリーム（Media3） |
|---|---|---|
| OFF | 検証あり | 検証あり |
| ON | 無検証 | 無検証 |

### 実装範囲

1. `SettingsRepository` に設定キーを追加
2. `NetworkModule` で設定値に応じて `trustAllCerts` / `hostnameVerifier` を適用・非適用
3. ストリームを `DefaultHttpDataSource` から **`OkHttpDataSource`** へ差し替え（`media3-datasource-okhttp` は `local_repo` に存在する）
4. 設定画面に項目を追加。**Cloudflare Access が設定されている場合は選択できないようにする**（トークンを無検証の経路で送らせない）
5. 初回起動時の確認ダイアログ

### Cloudflare Access のヘッダ付与は変更しない

ストリーム側は現在 `setDefaultRequestProperties(cfAccessHeaders)` で手動付与している（`LivePlayerViewModel.kt:719, 844`）。`OkHttpDataSource` にすると `CloudflareAccessInterceptor` も効くようになるが、**Interceptor は `header(name, value)` を使っており同名ヘッダを上書きする**（`addHeader()` ではない）ため、同じ値で上書きされるだけで重複しない。

**手動付与はそのまま残す。** Cloudflare Access の実環境で検証できないため、動作が変わる変更を入れない。重複に実害はなく、`setDefaultRequestProperties` は接続先を問わず付与する一方 Interceptor はホストを限定するので、両方あることでむしろ堅い。整理は検証できる環境が整ってから。

### 既定値

**既定 OFF（検証あり）＋ 初回起動時の確認ダイアログ**で進める方針。ただし **Fire TV での検証結果次第**。

| 検証結果 | 方針 |
|---|---|
| `trustAllCerts` なしで接続できる | ISRG Root X1 の補完で解決済み。**既定 OFF** |
| 接続できない | `trustAllCerts` が今も必要。**既定 ON** とし、オプションは「無効化できる」方向で提供 |

## 検証方法

`NetworkModule.kt` の `trustAllCerts` と `hostnameVerifier` の適用を外しただけのデバッグビルドを作り、Fire TV Stick 4K Max 第1世代（Fire OS 7 / Android 9）で KonomiTV へ接続する。

```sh
# 2箇所から適用を外す
#   trustAllClient():        builder.sslSocketFactory(...).hostnameVerifier { _, _ -> true }
#   provideOkHttpClient():   OkHttpClient.Builder().sslSocketFactory(...).hostnameVerifier { _, _ -> true }
./gradlew assembleDebug
adb connect <Fire TVのIP>:5555
adb install -r app/build/outputs/apk/debug/app-universal-debug.apk
```

**番組表の取得（API）とライブ視聴（ストリーム）の両方を確認する。** Issue #136 と同じ切り分けができる。

## 設定変更の反映タイミング

`provideOkHttpClient` は `@Singleton` なので、**設定を変更してもアプリを再起動するまで反映されない**。動的に差し替えるには接続プールや Interceptor の再構成が必要で影響範囲が広い。

**設定変更時に「アプリの再起動が必要」と案内する**方針。この設定を頻繁に切り替える場面は想定しにくい。

## セットアップウィザードに含めるか

含めない方針。この設定は**本来ほとんどの利用者が触る必要がない**（KonomiTV の初期状態は Akebi による正規の証明書を使う）。ウィザードに出すと意味が分からないまま有効にしてしまう恐れがある。

**接続に失敗したときの案内として提示する**のが適切。詳細は [setup_wizard.md](setup_wizard.md) を参照。

## 未確認事項

- **Fire TV での検証**（最重要）。これが決まらないと既定値を決められない
- Issue #136 の報告者の環境が、Akebi を使わず**自己署名証明書を手動で設定した**ケースかどうか。報告には「初期状態でセットアップされるものから何も変更していない」とあるが、`https://ローカルIP:7000` という URL 形式で接続しているため、**Akebi の `local.konomi.tv` 形式を使っていない**可能性がある。その場合は Akebi の証明書がホスト名と一致せず検証に失敗する（`hostnameVerifier` の無効化で通っていた）
- `VideoPlayerManager.kt:254` の `DefaultHttpDataSource` が Cloudflare Access のヘッダを付与していないように見える点（録画再生で Cloudflare Access 配下のサーバーを使えるか）

## 参考

- Issue #136
- `d5c40a2`（2026-02-11）— `trustAllCerts` 導入
- `54cba80`（2026-08-17）— ISRG Root X1 / GTS Root R4 の追加
- KonomiTV Readme — `https://aa-bb-cc-dd.local.konomi.tv:7000/` の URL について
- https://github.com/tsukumijima/Akebi — Akebi の技術解説
- 調査日: 2026-12-12
