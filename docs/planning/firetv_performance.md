# Fire TV 向け 高速化・安定性改善 — 現状調査と計画

- 対象ブランチ: `features/1.2.0-beta`(調査時点 `5c14f17`)
- 調査日: 2026-12-27
- 対象端末: Fire TV Stick 4K(第1世代)
- 調査方法: ソースの読解と、エミュレータでの再現試験(0章)。**実機では未確認**。1章の「影響」は、0章で確かめたもの以外は推定。

## 0. エミュレータでの再現試験(2026-12-27)

### 条件
- Android 7.1(API 25)arm64、RAM 1.5GB、2コア、1920x1080 / 320dpi。アプリのヒープ上限は 384MB(`largeHeap`)。
- 実機との違い: Fire OS ではない、32bit ではない、GPU はホストのもの。実機のヒープ上限は未確認。
- そのままでは実機より速すぎて差が出ないため、`taskpolicy -b -p <エミュレータのPID>` で効率コアに閉じ込めて測った。**絶対値は実機の値ではない。** 同じ条件どうしの比較にだけ使う。
- 手順: `tools/firetv_perf/measure.sh`(モックサーバーは `tools/mock_konomi_server/`)。

### 0.1 【最優先】実サーバーで必ずクラッシュする
大規模な実サーバー(EPGStation、897局、録画 約2.2万件)に接続すると、起動から約20秒で `OutOfMemoryError`。3回中3回再現した。

- 直接の原因: `EpgRepository.saveToFileCache` が番組表全体を `gson.toJson()` で1本の文字列にする(約144MB の確保)。`catch (e: Exception)` では `OutOfMemoryError` を拾えない。読み込み側も全体を `readText()` している。
- **この2箇所をストリーム処理にするだけでは直らない。** 一時パッチで起動はできたが、直後の Java ヒープは約309MB。続く測定中に7回メモリ不足で落ちた(パッチは元に戻してある)。
- 根本原因: 番組表の持ち方。GR だけで1日 約10MB(約1.1万番組)、3日で 約31MB(約3.3万番組)の JSON がある。ホームは起動時に GR/BS/CS の3日分を並行して取得し(`HomeViewModel.fetchAllTypeGenrePickup`)、`EpgRepository.memoryCache` は解放しない。

### 0.2 カーソル移動の遅さ(モック、130局・録画3000件)
16ms を超えたフレームの割合(3回の範囲)と、90パーセンタイル。

| 画面 | janky | p90 | 全 AOT コンパイル後の janky |
|---|---|---|---|
| ホーム | 68〜77% | 53〜81ms | 55〜68% |
| ライブ | 77〜88% | 65〜77ms | 73〜79% |
| 番組表 | 75〜91% | 48〜65ms | 76〜84% |

- 全 AOT でも改善は小さく、JIT は主因ではない。
- 番組表も遅い。「作り直さない」方針は変えないが、後回しにせず原因を調べる。
- 抑制をかけない状態では3画面とも janky 1%未満だった。
- R8 の効果と B1〜B6 の寄与は**まだ測っていない**。

## 0.3 実施した修正と確認結果(ブランチ `fix/epg-memory-1.2.0-beta`)

| 修正 | 確認結果(エミュレータ + 実サーバー) |
|---|---|
| 番組表のメモリ対策(ストリーム読み書き、放送波1つだけ保持、順次・1日単位の取得) | クラッシュなし。Java ヒープは 160〜255MB で、目標の 150MB は未達 |
| 端末性能で切り替え(`DeviceProfile`: 画像キャッシュ、再生バッファ、フェード、`onTrimMemory`) | ビルドと起動のみ。**再生は未確認** |
| `series_id` / `video_duration` のインデックス(DB v15→16) | 移行後も録画 21,976件と履歴を保持 |
| アップデート通知を別ウィンドウ化 | 戻るキー・「後で」で閉じ、カーソルは元の位置に残る |
| 利用者が移動した後は、古いフォーカス要求を捨てる | 録画一覧で位置が保たれることのみ確認。**報告された症状そのものは再現していない** |
| 同期進捗・スクロールでの画面全体の作り直しを削減 | **効果は未測定**。録画一覧は janky 90%、p95 650ms でまだ重い |

### 残り
- Baseline Profile の作り直し
- 録画一覧・番組表の描画の重さ
- 更新確認の取得先が本家の `version.json` のまま(fork 版では署名が違うと上書きできない)
- DB のスキーマ変更時に全テーブルを削除する設定(`fallbackToDestructiveMigration`)

## 0.4 R8 の有効化と再コンポーズ削減の計測

エミュレータ(負荷を絞った状態)+ 実サーバー、`tools/firetv_perf/measure.sh 3`。p90 の3回の中央値(ms)。実機の値ではない。

| 画面 | 修正前 | R8 のみ | R8 + 再コンポーズ削減 |
|---|---|---|---|
| 録画一覧 | 250 | 150 | 121 |
| ライブ | 73 | 57 | 57 |
| ホーム | 48 | 48 | 42 |
| 番組表 | 61 | 61 | 57 |

- 「修正前」はメモリ対策・フォーカス修正を含む状態。録画一覧は同じ版でも 77〜150ms とばらつく。
- R8 は難読化なし(`-dontobfuscate`)、full mode 無効、リソース削除なし。
- 3版とも計測中に例外なし。**未確認**: 録画・ライブの再生と復帰(ライブの復帰先の扱いを変更した)、字幕・実況、SMB 再生、設定の保存と読み込み。R8 はこれらに影響し得るため、実機で確認が必要。

## 0.5 長押し・描画段階の確認と、先頭へ戻る処理の削除

- **長押し(5秒)**: 入力の遅れは最大23ms、離した後の進み過ぎなし。入力の間引きは不要(`tools/firetv_perf/longpress.sh`)。
- **描画の内訳**(録画一覧、`framestats.py`): 速度制限あり p90 55ms(うち開始の遅れ 44ms)、制限なし p90 9ms。
  0.3〜0.4 の表の値は速度制限の影響が大きく、実機の体感の指標にはならない。
- 録画一覧・シリーズ表示で、戻り先が見つからない時に先頭へ飛ぶ処理を削除。利用者が移動した後の「先頭へ」も無視する。
  **未確認**: 再生から戻る経路(実サーバーでの再生はしていない)。

## 1. 調査結果

### 1.1 全体に効いているもの

| # | 事実 | 影響(推定) | 場所 |
|---|---|---|---|
| A1 | release でも `isMinifyEnabled` / `isShrinkResources` がコメントアウトされ、R8 が働いていない | Compose は R8 なしだと実行が目に見えて遅く、APK も大きい(公開版 1.1.1 の armeabi-v7a は約 123MB)。起動と操作の両方に効く | `app/build.gradle.kts` `buildTypes.release` |
| A2 | Baseline Profile の最終更新が 2026-03-02。生成シナリオは起動後に下キーを 3 回押すだけ | 起動直後やタブ移動、各一覧が JIT 実行になり、初回操作が引っかかる | `app/src/release/generated/`, `baselineprofile/` |

### 1.2 カーソル移動

| # | 事実 | 影響(推定) | 場所 |
|---|---|---|---|
| B1 | `lazyListState.layoutInfo` をコンポーズ中に直接読んでいる | **ホーム画面全体がスクロールの毎フレーム再コンポーズされる**。最有力の原因 | `ui/home/HomeContents.kt:188-200` |
| B2 | 同じ関数で `animatedScrollProgress`(tween 300ms)を composition で読んでいる | アニメーション中も毎フレーム再コンポーズ | `HomeContents.kt:197, 343` |
| B3 | フォーカス移動のたびに `pendingHeroInfo` が変わり、`LaunchedEffect` のキーとして本体で読まれる | 1 回の移動でホーム全体が再コンポーズ | `HomeContents.kt:127-137` |
| B4 | ライブ一覧も `pendingChannel` で同じ構造 | 1 回の移動で `LiveContents` 全体が再コンポーズ | `ui/home/LiveContents.kt:136-141, 294` |
| B5 | カードごとに `groupedChannels.values.flatten().find` | 表示のたびに全局を走査し、リストも生成する | `ui/home/components/HomeSections.kt:124` |
| B6 | カードのサムネイルが `crossfade(true)`(全体設定の `false` を上書き)、8 箇所 | スクロール中に合成負荷が増える | `LibraryCards.kt`, `HomeCards.kt`, `RecordedCard.kt` ほか |
| B7 | フォーカス復帰や準備完了の判定が固定 `delay`(50〜400ms、保険 3s) | 画面の切り替えや戻る操作が待たされる。取りこぼすとフォーカスが迷子になる | `ui/home/`, `ui/video/` 各所 |

番組表は、描画フェーズでの状態読み取りや文字レイアウトのキャッシュが既に入っている。作り直しはせず、計測して残りがあれば直す。

### 1.3 安定性・メモリ

| # | 事実 | 影響(推定) | 場所 |
|---|---|---|---|
| C1 | 録画再生のバッファが上限 150MB・最大 120 秒、`prioritizeTimeOverSizeThresholds=false` | 1GB 級の Stick(32bit)でメモリ不足や強制終了の恐れ | `ui/video/player/VideoPlayerManager.kt:393-399` |
| C2 | `onTrimMemory` の処理がない。Coil はヒープの 25%、`largeHeap=true` | メモリ逼迫時に何も手放さない | `MainApplication.kt` |
| C3 | 未捕捉例外を端末に残す仕組みがない | 利用者の端末で落ちても原因が追えない | 全体 |
| C4 | OkHttp の構築で `runBlocking` により DataStore を読む | 注入がメインスレッドで走る場合、起動が止まる(要計測) | `di/NetworkModule.kt:91, 104, 170, 221, 225` |
| C5 | 局一覧のポーリングは `isPollingPaused` と `stopPolling()` 頼み | アプリが背面にある間も通信が続く可能性(**未確認**) | `viewmodel/ChannelViewModel.kt:270-372` |

ライブ視聴の `ON_STOP` でのプレイヤー解放と、録画再生の `release()` は実装されている。

## 2. 改善計画

**最初に Phase A を行う。** 以降は上から順に、1 項目 = 1 ブランチ(`fix/<内容>-1.2.0-beta`)= 1 PR。各 Phase の後で Phase 0 と同じ計測を取り直す。

### Phase A: 番組表のメモリ不足(0.1)
1. キャッシュの読み書きをストリーム処理にする。
2. ホームのピックアップは、3日分を丸ごと持たず、必要な項目だけに絞る。取得は放送波ごとに順番に行い、対象期間も見直す。
3. `memoryCache` に上限を設け、表示していない放送波は手放す。番組の `detail` など一覧に不要な項目は保持しない。
4. 番組表画面は、表示する時間帯と局を分けて取得する。
- 完了条件: 上記の実サーバーで、起動・全タブの移動・番組表の放送波切替を繰り返しても落ちず、Java ヒープがおおむね 150MB 以下。

### Phase 0: 計測の基準を作る
1. Fire TV 実機を `adb connect` し、機種・Fire OS・RAM を記録する。
2. release ビルドで次を測る: 冷間起動時間(`am start -W`)、ホーム・ライブ一覧・録画一覧・番組表でキーを連打したときの `dumpsys gfxinfo`、録画再生 30 分後の `dumpsys meminfo`。
3. キー操作は `adb shell input keyevent` のスクリプトにして、毎回同じ手順で比べる。
4. Compose Compiler のレポートを出し、再コンポーズが多い箇所を確かめる。

### Phase 1: カーソル移動(B1〜B6)
- B1/B2: スクロール位置は `derivedStateOf` の中だけで読み、インジケーターは `Modifier.offset { }` か `drawBehind` で描画フェーズに読む。
- B3/B4: ヒーロー表示を子 composable に分け、状態の読み取りをその中に閉じる。デバウンスは `snapshotFlow` + `collectLatest`。
- B5: 親で `remember` した `id -> channel` の Map を渡す。
- B6: カード側の `crossfade(true)` を外す。
- 完了条件: フォーカスを 1 つ動かしたとき、画面全体が再コンポーズされない。gfxinfo の janky frames と 90 パーセンタイルが基準より下がる。

### Phase 2: ビルド最適化(A1、A2)
- R8 と資源圧縮を有効化する。**壊れやすいので単独の PR にする。** 確認が必要な keep 対象は、Gson/Retrofit で読み書きするクラス(`data/model` の外にも `fromJson` を使う箇所がある)、JNI、libVLC、jcifs-ng、DanmakuFlameMaster、Ktor、Gemini SDK。
- 3 バックエンド(KonomiTV / EDCB / EPGStation)、SMB 再生、字幕、実況コメント、QR 設定を実機で一通り確認する。
- Baseline Profile の生成シナリオをホームの移動、タブ切替、録画一覧、番組表まで広げて作り直す。

効果は大きい見込みなので、実機確認がすぐできるなら Phase 1 より先に回してもよい。ただし Phase 1 の前後比較は、同じビルド設定どうしで行う。

### Phase 3: 安定性(C1〜C5)
- C1: `ActivityManager.memoryClass` と `isLowRamDevice` でバッファ上限を切り替える(低メモリ端末は 40〜60MB 程度から実測で調整)。シークの体感が悪化しないことも確かめる。
- C2: `onTrimMemory` で Coil のメモリキャッシュと番組表のキャッシュを解放し、低メモリ端末は Coil を 15% にする。
- C3: クラッシュをファイルに残し、次回起動時に設定画面から確認できるようにする(外部送信はしない)。
- C4/C5: 計測とログで実際に起きているかを確かめてから直す。

### Phase 4: 残り
- B7: 固定 `delay` を `requestFocusWhenReady` のような「準備できたら実行」に置き換える。フォーカスの回帰が起きやすいので、`docs/design/focus_management.md` に沿って画面ごとに分ける。
- 録画一覧、予約、設定画面を同じ観点で調べる(今回は未調査)。
- Phase 0 の計測で番組表が遅ければ、個別に調べる。

## 3. 未調査・前提
- 録画一覧、予約、設定、SMB、EDCB 通信の内部は詳しく読んでいない。
- 自動テストはないため、確認は実機の手動操作が中心になる。
- ビルドには `git submodule update --init --recursive`(libaribcaption)と、Git 管理外の Noto Sans JP フォントを `app/src/main/res/font/` に置く必要がある。
