# Komorebi

**Komorebi** は、KonomiTV、EDCB、EPGStation バックエンド、Mirakurun（オプション）に対応した、Android TV 向けの高機能視聴クライアントアプリです。
モダンな UI と直感的なリモコン操作、市販のハイエンドレコーダーを凌駕する高度なストリーミング制御を組み合わせ、これまでにない快適なテレビ視聴体験を提供します。

> [!NOTE]
> これは [BeerEgg2001/Komorebi](https://github.com/BeerEgg2001/Komorebi) の**非公式フォーク**です。
> 視聴位置を、設定した送信先に報告する機能を追加する予定です。
> このフォークで起きた不具合は、本家には報告しないでください。

## 視聴位置の報告(このフォークの機能)

「設定 → 接続設定 → RecShelf 連携 → 視聴位置の報告先 (URL)」にアドレス(例: `http://100.x.x.x:8765`)を入れると、録画の視聴位置を送ります。空なら何も送りません。
パスを省くと、`/api/playback/report` に送ります。再生中は30秒ごと、止めたとき・戻ったときにも送ります。つながらないときは端末に残し、アプリが動いている間に送り直します(録画ごとに、いちばん先まで見た位置の1件)。

送る形式(`POST`、`Content-Type: application/json`):

```json
{"backend": "konomitv", "video_id": 25385, "position": 1615.6, "duration": 1800.0, "watched_at": "2026-01-20T21:00:00+09:00"}
```

`backend` は録画番組 ID(`video_id`)を持つシステム(`konomitv`・`edcb`・`epgstation`)、`position` と `duration` は秒です。
2xx が返れば送れたとみなします。400・422 は送り直しません。

---

## 📥 インストール方法

Komorebiは Google Play ストア等のアプリストアでは配布していません。GitHubの [Releases](https://github.com/BeerEgg2001/Komorebi/releases) ページからAPKファイルを直接ダウンロードし、手動でインストールする形になります。
初回インストール後は、アプリ起動時の自動チェックに加え、設定画面（一般設定 → システム設定 → 「アップデートを確認する」）からも手動でバージョンアップを確認・適用できるため、毎回この手順を踏む必要はありません。

### 1. 「提供元不明のアプリ」のインストールを許可する

初期状態では、ストア以外からのアプリインストールはブロックされています。事前に端末側で許可設定を行ってください。

* **Fire TV**: 設定 → マイFire TV（Deviceの場合もあり）→ 開発者オプション → 「提供元不明のアプリ」から、インストールに使うアプリ（後述のDownloaderなど）を「オン」にする
* **Android TV / Google TV**: 設定 → アプリ → 特別なアプリアクセス → 不明なアプリのインストール → インストールに使うアプリを選択し「許可」する

### 2. APKをダウンロードしてインストールする

#### 方法A: Downloaderを使う（推奨・リモコン操作だけで完結）

PCを使わず、テレビ本体だけでインストールできる方法です。

1. Fire TV/Android TVのアプリストアで「**Downloader**」（AFTVnews製）を検索してインストールする
2. Downloaderを起動し、URL入力欄に以下を入力する

   ```
   https://github.com/BeerEgg2001/Komorebi/releases/latest/download/Komorebi-universal-release.apk
   ```

   このURLは常に最新のStable版（Universal版）を指すため、毎回リリースページでバージョンを確認する必要はありません。
   端末のCPUアーキテクチャに絞った軽量版（`armeabi-v7a` / `arm64-v8a`）を使いたい場合は、[Releasesページ](https://github.com/BeerEgg2001/Komorebi/releases)から該当のAPKを直接ダウンロードしてください。
3. ダウンロード完了後、画面の指示に従ってインストールする

#### 方法B: PCからadbでインストールする

PC操作に抵抗がない方向けの方法です。

1. TV端末側で「ネットワークADBデバッグ」を有効にする
2. [Releasesページ](https://github.com/BeerEgg2001/Komorebi/releases)からお使いの端末に合ったAPKをPCへダウンロードする
3. PCで `adb connect <TV端末のIPアドレス>` を実行して接続し、続けて `adb install <ダウンロードしたAPKのパス>` を実行する

> **配布ファイルについて**: 各リリースには、あらゆる端末で動作する **Universal版**（サイズ大）に加え、`armeabi-v7a` / `arm64-v8a` 向けの軽量版を用意しています。ファイルライブラリ（SMB）機能で使用している `libVLC` のサイズが大きく、低スペック機ではUniversal版のインストールに失敗する場合があるための措置です。動作に不安がある場合は、端末のCPUアーキテクチャに合った軽量版のご利用をおすすめします。

> **軽量版の選び方**: 軽量版はCPUアーキテクチャが一致しないとインストールできません（`INSTALL_FAILED_NO_MATCHING_ABIS`）。
>
> * **Fire TV シリーズ（Fire TV Stick / Stick 4K / Stick 4K Max / Fire TV Cube など）は、世代やFire OSのバージョンを問わず `armeabi-v7a` を選んでください。** [Amazonの公式仕様](https://developer.amazon.com/docs/device-specs/device-specifications-fire-tv-streaming-media-player.html)では、Fire OS 6 / 7 / 8 のいずれの機種も Application ABI が 32bit と明記されています。SoC自体は64bit対応でも**OS側が32bitに制限されているため、`arm64-v8a` 版はインストールできません**。
> * **Android TV / Google TV 搭載テレビなどは機種によって異なります。** 以下のコマンドで端末のABIを確認できます（開発者オプションでadbデバッグを有効にした状態で実行）。
    >
    >   ```sh
>   adb shell getprop ro.product.cpu.abi
>   ```
>
> 確認が難しい場合や判断に迷う場合は、両方のアーキテクチャを含む **Universal版**をご利用ください。

---

## ⚠️ 【重要】初回セットアップとバックエンド環境について
* **初回セットアップ**: インストール後の初回起動時は、**KonomiTV**・**EDCB**・**EPGStation** のいずれか、および **Mirakurun（オプション）** のサーバー設定が必要です。画面の指示に従ってIPアドレスやポート番号を入力してください。バックエンドにMirakurunを使用していない場合は、MirakurunのIPアドレスとポート番号の入力は不要です。
* **EDCBをご利用の方へ**: ライブ視聴・録画視聴のいずれについても、連携スクリプトの配置が必要です。各リリースに添付されている `Komorebi Configurator`（Windows用）または `setup.sh`（Linux用）を実行し、最新の `resolver.lua` を設定してください。さらに、録画番組への「直接アクセス」再生でシーンサーチのサムネイル画像を表示する場合は、同梱の `Komorebi Thumbnailer` によるサムネイル生成も必要です。
* **EPGStationをご利用の方へ**: [stuayu氏によるFork版EPGStation](https://github.com/stuayu/EPGStation) での動作を確認しています。本家EPGStationでの動作は未確認です。
  * Komorebiは EPGStation のログイン認証に対応していません。EPGStation の `config.yml` で `auth.enabled: true` にしていると、HLS再生が約15秒で停止し、予約・自動予約条件の追加/変更/削除も失敗します。Komorebiから利用する場合は `auth.enabled` を設定しない（既定で無効）か、`false` にしてください。
* **Cloudflare Zero Trust（Cloudflare Access）配下の環境をご利用の方へ**: 接続設定画面からサービストークン（Client ID / Client Secret）を入力することで、各バックエンドへ接続できます。

---

## 💻 動作環境

以下の環境で動作確認しております。Android 7.1.2、Fire OS 6以上のOSが必要です。（おおよそ2021年以降の機種であれば利用できると思います）
機種ごとの確認報告などは作者X([@tamago0602](https://x.com/tamago0602))へご連絡いただければ、とても嬉しいです。

* REGZA 55X8900K (Android TV 10)
* Fire TV Stick 4K Max 第一世代 (Fire OS 7 Android 9ベース)
* Fire TV Stick 4K Max 第二世代 (Fire OS 8 Android 11ベース)
* Mirakurun（4.0.0-beta.16）＋KonomiTV v0.13.0 beta
* EDCB-Wine（xtne6f版EDCB＋EMWUI）等の Linux/Windows EDCB 環境
* LinuxネイティブEDCB（xtne6f版EDCB 260331リリース＋EMWUI）環境
* EPGStation（stuayu氏によるFork版）環境

---

## 📱 実装済み機能

### 🏠 ホームタブ
アプリ起動時に最初に表示される、Komorebiのポータル画面です。テレビの大画面に最適化されたリッチなUIで、今すぐ見たいコンテンツへ直感的にアクセスできます。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/73a372f0-40dc-45a1-bead-eed42006ac8c" />

* **ダイナミック・ヒーローダッシュボード**: リモコンのフォーカス移動に合わせて、バックグラウンドで高速にAPIと通信し、高画質な背景画像や番組のあらすじ、視聴プログレスバーがシームレスなアニメーションとともに切り替わります。
* **AIコンシェルジュ機能 (Gemini連携)**: リッチテキスト（マークダウン）の太字や箇条書きに対応したAIが番組探しをサポートします。無機質にならないよう「装飾を保ったままのタイピングアニメーション」を独自実装し、視認性と演出を両立しています。
* **時間連動テーマ**: 朝・昼・夕方・夜の時間帯に合わせて、自動的にUIのカラーパレットや背景のグラデーションが美しく変化する「木漏れ日」「カイル」テーマを搭載。時間帯ごとのエモーショナルな配色で視聴体験を彩ります。

  ※ 設定画面→ホーム画面設定からライトテーマ、ダークテーマ、時間連動テーマの切り替えが可能です

### 📡 ライブタブ & ライブ視聴画面 (Live Player)
現在放送中のテレビ番組を、直感的な操作で快適に探して視聴するための機能群です。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/3eb77f47-1847-4ac9-8a36-0000c88b0169" />

* **アプリ内PiP（ピクチャー・イン・ピクチャー）**: ライブ視聴中や録画再生中にリモコンの「戻るキー」を長押しすると小窓表示になり、番組を見ながら録画の検索や番組表の確認などのマルチタスクが可能です。
* **L字クロップ機能**: ニュース番組等のL字画面（情報テロップ）に合わせて、映像だけをクロップして画面いっぱいに拡大表示できます。
* **多様なバックエンド対応**: KonomiTV、Mirakurunに加え、EDCB（EMWUI経由のトランスコード再生・二画面同時視聴）、EPGStation（stuayu Fork版）にも対応しています。
* **オリジナル画質での視聴（KonomiTV）**: KonomiTV最新masterバックエンドと組み合わせることで、トランスコードを介さないオリジナル画質（MPEG-2 TS直接再生）でのライブ視聴が可能です。
* **サブチャンネル表示切替**: 設定からサブチャンネルの表示・非表示を簡単に切り替え可能です。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/dce9c7be-019d-485f-91be-dae8223b7cce" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/94818de5-1f46-4134-84d8-947d66405dc4" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/9d65ef86-da41-4b62-bb5d-f052f71db976" />

* **直感的なザッピングUI**: 視聴を止めずに「下キー」でチャンネルのミニリストを展開し、「左右キー」でシームレスにチャンネル切り替えが可能です。「上キー」からは主/副音声、字幕、ストリーミング画質の変更が行えるサブメニューへアクセスできます。
* **実況コメントのリアルタイム同期**: KonomiTV等のAPIと連携し、専用エンジンでテレビ画面上にコメントを滑らかに描画します。
* **ARIB字幕のネイティブ描画**: `libaribcaption` ベースのネイティブ実装（JNI経由）を採用し、ライブ視聴・二画面視聴で安定した字幕表示を実現しています。
* **マニアックな信号情報表示**: 特定のキー操作で、現在の映像解像度、フレームレート、音声フォーマット等を画面左上に表示する「REGZA風オーバーレイ」を搭載しています。

### 🎬 ビデオタブ & 録画視聴画面 (Video Player)
録画した膨大な番組ライブラリから見たい番組を素早く見つけて再生するためのポータル画面です。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/b339b4af-1d9c-41ed-8f39-95f76c8d9ecf" />

* **自動CMチャプタースキップ**: TvtPlay形式・Amatsukaze形式のチャプターファイルやKonomiTVのメタデータに含まれる「CM区間」を自動判定し、本編のみを連続再生します。
* **EDCB 直接アクセス & トランスコード視聴**: EDCB環境において、`api/xcode` を利用した柔軟な画質でのトランスコード再生や、シークが高速になる公開フォルダへの「直接アクセス」（オリジナル画質でのTS直接再生）をサポートします。
* **EPGStation 録画視聴**: EPGStation（stuayu Fork版）環境の録画番組も、他バックエンドと同様にシームレスに視聴できます。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/66341a78-96a4-49bd-9977-9d59853920fd" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/af6bbb3e-e210-49e7-9f6f-556e4e6d50c1" />

* **スマートスキップ機能**: 番組にチャプター情報が含まれているかどうかで、リモコン操作が自動的に最適化されます。
  * 短押し: 30秒スキップ / 10秒戻し
  * 長押し（チャプターあり）: 次/前のチャプターへ瞬時にジャンプ
  * 長押し（チャプターなし）: 3分スキップ / 1分戻し（CM飛ばしに最適）
* **シーンサーチ（チャプター一覧）**: 下キー長押しで画面下部にチャプターのサムネイル画像とタイムラインを一覧表示し、見たいシーンへ一気にジャンプ可能です。

### 🗂️ 録画リスト画面
数千〜数万件に及ぶ録画ライブラリを管理・検索する総合画面です。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/320c8e2f-2230-4ef9-8102-06f29efcde63" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/32198e8b-676b-42a1-9aeb-aa6fa1698ee3" />

* **多角的なカテゴリ・フィルター**: 「未視聴」「シリーズ別」「ジャンル別」「曜日別」など、多様な切り口で瞬時に絞り込みが可能。
* **スマートキーワード自動予約**: 録画リストの単発番組のサブメニューから、直接「キーワード自動予約」の条件を手軽に作成できるようになりました。
* **フォーカス迷子の徹底排除**: 独自の `FocusTicketManager` と半透明オーバーレイ機構により、TV特有の「非同期描画と十字キー操作のズレ」を解決し、確実に元の位置へフォーカスが復帰します。

### 📁 ファイルライブラリ (SMB) 【NEW】
NASや共有フォルダ上のメディアファイルを直接再生できる新機能です。

* **SMBダイレクト再生**: 再生エンジンに強力な `libVLC` を採用し、幅広いコンテナやコーデックの動画ファイルをネットワーク越しにそのまま再生可能です。
* **ハイブリッド・チャプター解析**: 動画と同じ階層にある `.chapter` (TvtPlay形式) や `.chapter.txt` (Amatsukaze形式) の外部チャプターを自動で読み込みます。MP4内部のチャプターとも自動で競合を解決し、シークバーに「CMスキップ帯」と「マーカー」を統合して表示します。
* **ピン留め機能**: よくアクセスするフォルダやファイルを「決定ボタン右メニュー」からピン留めし、一発で開けるショートカット機能を提供します。
> **Guest（ゲスト）接続で再生できない場合**
>
> 一部の環境では、ゲスト接続（ユーザー名を空欄にした設定）でファイル一覧は表示できるのに、動画の再生だけが失敗することがあります（`VLCエンジン: 再生エラーが発生しました`）。一覧取得と再生で送っている SMB 認証の方式が違うことが原因です。
>
> この場合は、接続設定の**ユーザー名に `guest` と入力**（パスワードは空のまま）すると再生できることがあります。
>
> ただし**この指定が逆に動作しない環境もあります。** `guest` と入力するとファイル一覧の取得方式も変わるため、サーバーの設定によっては一覧が表示できなくなります（`Logon failure: unknown user name or bad password` と表示されます）。**その場合はユーザー名を空欄に戻してください。**
>
> なお **DVD-Video の ISO ファイルは再生できません**（同梱している libVLC に DVD 用のデマルチプレクサを含めていないため）。

### 📅 番組表タブ
テレビの大画面で一覧性が高く、サクサク動作する電子番組表（EPG）です。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/207c969a-5fbf-4cad-9cc2-74cbf2291a9a" />

* **高速・なめらかな描画エンジン**: Canvasを用いた独自の描画エンジンを採用し、数日分・数十チャンネルの巨大なグリッドでもカクつくことなくシームレスにスクロール可能です。
* **表示カスタマイズ**: 設定から表示チャンネル数、表示時間幅、文字サイズを変更でき、お好みの見やすさに調整できます。
* **UIブラッシュアップ**: 左側の時間軸（時間バー）の背景色がテーマのベースカラーに馴染む合成色で描画され、ライトモードや時間連動テーマ適用時でもUIが美しく調和します。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/1e77cc0b-1715-4051-814b-facef6fdb9cf" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/01981537-a84c-4fd4-a785-e3273f3b3066" />

### ⏰ 録画予約タブ
市販のハイエンドレコーダーを凌駕する高度な予約管理システムです。

* EPGからのワンボタン予約に加え、除外キーワード、あいまい検索、重複回避（しない/同一/全チャンネル）、優先度設定、イベントリレー追従、録画後実行バッチの指定など、マニアックな条件をテレビ画面から直接設定できます。

<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/c6c434e6-d692-4a65-9703-90b235b77304" />
<img width="960" height="540" alt="Image" src="https://github.com/user-attachments/assets/abb75b5a-3a77-4938-8bce-73fdd9f7a14a" />

---

## 🛠 付属ツール
Komorebiの視聴体験を最大化するため、以下のツールを同梱しています。

* **Komorebi Configurator (`setup.sh` / Windows版ツール)**: EDCBでの「直接アクセス」に必要なシンボリックリンクやパス変換スクリプト(`resolver.lua`)を自動設定・更新します。
* **Komorebi Thumbnailer**: 録画ファイルからシークバー用のサムネイル画像（`.tile.webp`）を自動生成するツールです。

---

## ⚙️ 技術構成
最新のAndroid開発標準技術（Modern Android Development）を採用し、オールKotlin・Jetpack Composeで構築されています。

* **UI**: Compose for TV (TV Material3)
* **アーキテクチャ**: MVVM + Clean Architecture
* **DI**: Dagger Hilt
* **メディア再生**: Media3 (ExoPlayer) + FFmpeg Extension / libVLC (SMB再生用)
* **コメント描画**: DanmakuFlameMaster (カスタム調整版)
* **バックグラウンド処理**: WorkManager

---

## ビルド方法
※v0.4.0-betaからFFMpeg関連のバイナリを使用しないように変更しています。0.4.0-beta以降の場合はフォントファイルの追加のみでビルドできると思います。それ以前のバージョンをビルドする際は以下を参考にしてください。

## ビルド前の準備

フォントファイルと FFmpeg のバイナリは `.gitignore` に含まれているため、ビルド前に手動での準備が必要です。

### 1. フォントファイルの準備

フォントファイルは、手動でのダウンロードが必要です。

```sh
FONT_CSS=$(curl -fsSL "https://fonts.googleapis.com/css2?family=Noto+Sans+JP:wght@100;300;400;500;600;700" -A "Mozilla/5.0")
URLS=($(echo "$FONT_CSS" | grep -oP 'url\(\K[^)]+'))
curl -fsSL "${URLS[0]}" -o app/src/main/res/font/notosansjp_thin.ttf
curl -fsSL "${URLS[1]}" -o app/src/main/res/font/notosansjp_light.ttf
curl -fsSL "${URLS[2]}" -o app/src/main/res/font/notosansjp_regular.ttf
curl -fsSL "${URLS[3]}" -o app/src/main/res/font/notosansjp_medium.ttf
curl -fsSL "${URLS[4]}" -o app/src/main/res/font/notosansjp_semibold.ttf
curl -fsSL "${URLS[5]}" -o app/src/main/res/font/notosansjp_bold.ttf
```

### 2. media-decoder-ffmpeg のセットアップ

FFmpeg デコーダーは以下の手順での準備が必要です。プロジェクトルート直下の `media/` に配置します（`.gitignore` に含まれています）。

#### 2.1 AndroidX Media3 のクローン

プロジェクトのルートディレクトリで実行してください。

```sh
git clone --branch 1.4.1 --depth 1 https://github.com/androidx/media.git media
```

#### 2.2 Media3 1.4.1 の不足ファイルを補完

Media3 1.4.1 にはいくつかのファイルが欠落しているため、スタブを作成します。

```sh
# datasource_httpengine ディレクトリが欠落しているため作成
mkdir -p media/libraries/datasource_httpengine

# 多くのモジュールで proguard-rules.txt が欠落しているため空ファイルを作成
for dir in media/libraries/*/; do
    [ ! -f "$dir/proguard-rules.txt" ] && touch "$dir/proguard-rules.txt"
done
```

#### 2.3 FFmpeg のクロスコンパイル

NDK のパスは環境によって異なります。Android Studio の場合は SDK Manager > SDK Tools > NDK (Side by side) からインストールでき、インストール先は以下が一般的です。

| OS | 一般的なパス |
|---|---|
| Linux | `~/Android/Sdk/ndk/<version>` |
| Mac | `~/Library/Android/sdk/ndk/<version>` |

コマンドラインで確認する場合:
```sh
ls ~/Android/Sdk/ndk/        # Linux
ls ~/Library/Android/sdk/ndk/  # Mac
```

```sh
# FFmpeg ソースを decoder_ffmpeg が参照する場所に直接クローン
git clone --depth 1 https://git.ffmpeg.org/ffmpeg.git media/libraries/decoder_ffmpeg/src/main/jni/ffmpeg

# クロスコンパイル（NDK_PATH は自身の環境に合わせて変更してください）
NDK_PATH=/path/to/ndk/<version>  # 例: ~/Android/Sdk/ndk/28.2.13676358
HOST_PLATFORM=$(uname -s | tr '[:upper:]' '[:lower:]')-$(uname -m)  # linux-x86_64 / darwin-x86_64 / darwin-arm64
MODULE_PATH=media/libraries/decoder_ffmpeg/src/main

bash "${MODULE_PATH}/jni/build_ffmpeg.sh" \
    "${MODULE_PATH}" \
    "${NDK_PATH}" \
    ${HOST_PLATFORM} \
    21 \
    vorbis opus flac mp3 ac3 eac3
```

---

## 🤝 SpecialThanks!
本アプリの開発にあたり、以下の素晴らしいプロジェクトと成果物を活用させていただいております。

* **[tsreadex](https://github.com/xtne6f/tsreadex)**: TS ストリーム解析および読み込み処理の基盤。
* **[libaribcaption](https://github.com/xqq/libaribcaption)**: ARIB 字幕のデコード・描画ライブラリ。
* **[KonomiTV](https://github.com/tsukumijima/KonomiTV)**: 強力な API バックエンドおよび配信プラットフォーム。
* **[Mirakurun](https://github.com/Chinachu/Mirakurun)**: チューナー管理および配信 API。
* **[DanmakuFlameMaster](https://github.com/bilibili/DanmakuFlameMaster)**: ニコニコ実況およびNX-Jikkyoのコメント表示。
  |-> 作者の方は逝去されています。長年の貢献に感謝し、心よりご冥福をお祈りいたします。R.I.P.
* **[SCRename](https://github.com/rigaya/SCRenamePy)**: シリーズから探すの正規表現の参考にさせていただきました。


---
**Komorebi** の最新の進化をぜひお楽しみください！
さらなる改善案やバグ報告、特定のデバイスでの動作報告も、GitHub Issue や X にてお待ちしております。
