# リモコンキーの論理アクション層

## この文書の位置づけ

次版タスクの項目5（リモコンキーを使った選局・各種ショートカットキー）の設計。

「機種ごとにキーコードが違う」という問題に対し、**実装側で機種を網羅するのではなく、利用者が自分のリモコンのキーを割り当てられるようにする**という方針を具体化する。

**2026-12-13 時点で段階1〜2 を実装済み（PR #149）。段階3 以降は未着手。**

## 問題

### 1. TVリモコンの標準キーが一切使えない

実測したところ、コード中に登場するキーコードは次のとおり。

| キーコード | 参照数 | 種別 |
|---|---|---|
| `KEYCODE_BACK` | 34 | ナビゲーション |
| `KEYCODE_DPAD_UP` / `DOWN` / `LEFT` / `RIGHT` / `CENTER` | 計 50 | ナビゲーション |
| `KEYCODE_ESCAPE` / `ENTER` / `NUMPAD_ENTER` | 計 23 | ナビゲーション |
| `KEYCODE_PAGE_UP` / `PAGE_DOWN` | 2 | ナビゲーション |
| `KEYCODE_MEDIA_*`（8種） | 計 10 | **機能キー** |

**`KEYCODE_CHANNEL_UP` / `CHANNEL_DOWN`、数字キー、`KEYCODE_GUIDE` / `INFO` / `CAPTIONS` は 1 箇所も登場しない。** テレビのリモコンで最も使われるキーが、どれも効かない。

### 2. 機種ごとのキーコード差に実装で追従できない

Android TV 端末のリモコンは、同じ「番組表」ボタンでもメーカーごとに異なるキーコードを送る。独自のキーコードを使う機種もある。

**実装側で機種を網羅する方針は原理的に破綻する。** 未知のキーコードには追従できず、機種が増えるたびに分岐を足し続けることになる。

## 方針

**論理アクションを定義し、キーコードとの対応を利用者が変えられるようにする。**

```
物理キー (keyCode)  →  KeyBindingRepository  →  論理アクション  →  各画面の処理
                        (DataStore に保存)
```

これにより **Komorebi が知らないキーコードでも利用者自身が割り当てられる**ようになり、機種対応が実装の問題ではなくなる。

## 適用範囲 — ここが設計の要

`onKeyEvent` / `onPreviewKeyEvent` は **44 ファイル・200 箇所以上**に散在している。**これらをすべて論理アクション層に載せるのは現実的でないし、載せるべきでもない。**

実測した参照数が示すとおり、**大半はナビゲーション**（DPAD・BACK・ENTER）であり、これらは次の理由で対象外とする。

- **再割り当ての需要がない。** 十字キーと決定・戻るはどの機種でも同じキーコードで、変えたい利用者はいない
- **Compose のフォーカス機構と `BackHandler` が既に担っている。** 項目12 で整理した仕組みを壊すことになる
- **画面ごとに意味が違う。** 「左」はリスト内移動であったりパネル切り替えであったりし、論理アクションに抽象化できない

**論理アクション層が扱うのは機能キーのみ。** 対象は次の2箇所に集約される。

| 対象 | 現状 |
|---|---|
| `ui/live/LivePlayerState.kt` の `handleKeyEvent()` | ライブ視聴。既に状態クラスへ一元化済み |
| `ui/video/player/VideoPlayerState.kt` の `handleKeyEvent()` | 録画再生。同上 |

**2大プレイヤーが既に `handleKeyEvent()` へ一元化されているため、差し込み口はこの2箇所で足りる。** 他の 42 ファイルには手を入れない。

> 将来、番組表（`ModernEpgCanvasEngine.kt`、21 箇所）にもショートカットを足したくなった場合は、同じ仕組みを呼ぶだけで済む。最初から広げる必要はない。

## 論理アクションの定義

```kotlin
enum class KeyAction(val displayName: String, val scope: ActionScope) {
    CHANNEL_UP("次のチャンネル", ActionScope.LIVE),
    CHANNEL_DOWN("前のチャンネル", ActionScope.LIVE),
    CHANNEL_DIRECT("数字キーで選局", ActionScope.LIVE),
    OPEN_GUIDE("番組表を開く", ActionScope.LIVE),
    SHOW_INFO("番組情報", ActionScope.LIVE),
    TOGGLE_CAPTIONS("字幕の切り替え", ActionScope.BOTH),
    TOGGLE_AUDIO("音声の切り替え", ActionScope.BOTH),
    PLAY_PAUSE("再生 / 一時停止", ActionScope.VIDEO),
    SEEK_FORWARD("早送り", ActionScope.VIDEO),
    SEEK_BACKWARD("巻き戻し", ActionScope.VIDEO),
    CHAPTER_NEXT("次のチャプター", ActionScope.VIDEO),
    CHAPTER_PREV("前のチャプター", ActionScope.VIDEO),
    SPEED_UP("再生速度を上げる", ActionScope.VIDEO),
    SPEED_DOWN("再生速度を下げる", ActionScope.VIDEO),
}

enum class ActionScope { LIVE, VIDEO, BOTH }
```

`scope` を持たせるのは、**設定画面で「ライブ視聴」「録画再生」に分けて提示する**ため。全アクションを1つの長いリストで見せると、どちらで効くのか分からない。

## 既定値 — 標準キーコードは最初から割り当てておく

学習UIは「標準キーが効かない機種」のための救済であって、**全利用者に設定を強いるものではない**。標準的なキーコードは既定で割り当てておき、**何も設定しなくても動く**状態にする。

| 論理アクション | 既定のキーコード |
|---|---|
| `CHANNEL_UP` | `KEYCODE_CHANNEL_UP` |
| `CHANNEL_DOWN` | `KEYCODE_CHANNEL_DOWN` |
| `CHANNEL_DIRECT` | `KEYCODE_0` 〜 `KEYCODE_9`（特別扱い、後述） |
| `OPEN_GUIDE` | `KEYCODE_GUIDE` |
| `SHOW_INFO` | `KEYCODE_INFO` |
| `TOGGLE_CAPTIONS` | `KEYCODE_CAPTIONS` |
| `PLAY_PAUSE` | `KEYCODE_MEDIA_PLAY_PAUSE` |
| `SEEK_FORWARD` / `SEEK_BACKWARD` | `KEYCODE_MEDIA_FAST_FORWARD` / `REWIND` |
| `CHAPTER_NEXT` / `CHAPTER_PREV` | `KEYCODE_MEDIA_NEXT` / `PREVIOUS` |

**既存の実装済みキー（MEDIA 系）はこの既定値に吸収される。** 現在ハードコードされている分岐を、論理アクション経由に置き換える形になる。

## 保存形式

```kotlin
// DataStore: key_bindings = {"CHANNEL_UP": 166, "OPEN_GUIDE": 172, ...}
```

**論理アクション名 → キーコードの Map を JSON で1キーに保存する。** アクションごとに DataStore のキーを増やすと、アクション追加のたびに `SettingsRepository` が肥大化する。

既定値は**保存しない**。保存済みの Map に無いアクションは既定値を使う。こうしておくと、後から既定値を変えたときに「設定したことがない利用者」には新しい既定値が反映される。

### 競合の扱い

**1つのキーコードに複数のアクションを割り当てられないようにする。** 割り当て時に既存の対応を調べ、重複する場合は「このキーは既に『番組表を開く』に割り当てられています。置き換えますか？」と確認する。

**1つのアクションに複数のキーコードが対応することは許す。** 設計当初は「複数割り当ては実装が複雑になる割に需要が薄い」として禁じるつもりだったが、**既存の実装がそうなっていた**ため方針を変えた。

例えば「次のチャプター」は機種によって `MEDIA_NEXT` / `MEDIA_SKIP_FORWARD` / `MEDIA_STEP_FORWARD` のいずれかが飛んでくるため、既定値はこの3つをまとめて受けている。既定値を1つに絞ると**既存の挙動が変わってしまう**。

そのため `defaultKeyCodes` は `Set<Int>` とし、保存形式も配列にしている。ただし**学習UIで割り当てたときは1つに置き換える**（利用者が意図的に複数割り当てる手段は用意しない）。

## 数字キーによる直接選局

数字キーは他のアクションと性質が違うため、特別扱いする。

- **10個のキーをまとめて1つのアクションとして扱う。** 個別に割り当てさせない
- **入力バッファとタイムアウトが要る。** 「0」「1」「1」と押されたら 011ch。1桁押して一定時間（1.5秒程度）待てば確定、3桁入力で即確定
- **入力中の桁をオーバーレイ表示する。** 何を押したか見えないと使えない
- リモコンに数字キーがない機種もあるため、**学習UIでの再割り当て対象にはしない**（数字キーそのものが無いなら使わない機能）

バッファとタイムアウトは `LivePlayerState` に持たせる。オーバーレイは `LivePlayerOverlays.kt` に追加する。

## 学習UI

設定画面に「リモコンキーの割り当て」を新設する。

1. アクションの一覧を `scope` ごとに分けて表示し、現在割り当てられているキーを併記する
2. アクションを選ぶと「割り当てたいキーを押してください」のダイアログが出る
3. **押された生のキーコードをそのまま保存する。** Komorebi が知らないキーコードでもよい
4. 「既定に戻す」で保存値を消す

### ダイアログでキーを受け取る際の注意

**このダイアログだけは、ナビゲーションキーも含めてすべてのキーを横取りする必要がある。** 利用者が DPAD を割り当てようとする可能性は低いが、「押されたキーを記録する」という性質上、`onPreviewKeyEvent` で受けて消費する。

ただし**ダイアログを閉じる手段を残さなければならない。** `BACK` だけは割り当て対象から除外し、常にキャンセルとして扱う。これを忘れるとダイアログから出られなくなる。

## 未割当キーの可視化

**割り当てのないキーが押されたとき、そのキーコードを記録して設定画面に表示する。**

```
最後に押された未割当キー: keyCode = 172
```

これがあると、利用者が**自分のリモコンのキーコードを自力で調べられる**。問い合わせを受けたときも「設定画面のこの表示を教えてください」で済む。

記録は 2大プレイヤーの `handleKeyEvent()` で、どのアクションにも一致しなかった場合に行う。DataStore に最後の1件だけ保存すればよい。

## 専用キーが使える機種でのUI出し分け

「そのアクションが割り当て済みか」を問い合わせられるようにしておくと、次のような出し分けができる。

- 割り当て済みならサブメニューから該当項目を省く
- オンスクリーンにキーヒントを出す

**ただし最初の実装では行わない。** 割り当て状況で UI が変わると、利用者から見て「項目が消えた」と映る恐れがある。項目4（UI 刷新）で UI 全体を見直すときに、まとめて判断する。

## 実装の段階

| 段階 | 内容 | 規模 | 状態 |
|---|---|---|---|
| **1** | `KeyAction` の定義、`KeyBindingRepository`（DataStore）、既定値 | 小 | **完了** |
| **2** | `VideoPlayerState.handleKeyEvent()` を論理アクション経由へ書き換え。**既存のMEDIA系の挙動は変わらない** | 中 | **完了** |
| **3** | `CHANNEL_UP` / `DOWN`、`OPEN_GUIDE`、`SHOW_INFO`、`TOGGLE_CAPTIONS` を新規に追加 | 中 | 未着手 |
| **4** | 数字キーによる直接選局（バッファ・タイムアウト・オーバーレイ） | 中 | 未着手 |
| **5** | 学習UI と未割当キーの可視化 | 中 | 未着手 |

**段階2 までは利用者から見て何も変わらない。** 既存の挙動を論理アクション経由に移すだけで、ここで壊れていないことを確認してから段階3 以降へ進む。

## 実装して分かったこと

### `LivePlayerState` には機能キーが1つもない

実装前の想定では「2大プレイヤーの `handleKeyEvent()` が差し込み口」としていたが、`LivePlayerState` が扱っているのは `DPAD_*` / `BACK` / `ENTER` / `ESCAPE` だけで、**機能キーは1つも無かった**。

そのため**段階2 で書き換えたのは `VideoPlayerState` のみ**。`LivePlayerState` へ論理アクション層を通すのは、段階3 で `CHANNEL_UP` などを足すときになる。

### L字クロップのダイレクト調整モードは対象外

`VideoPlayerState` には L字クロップの調整モード中だけ効く分岐があり、そこでは `PAGE_UP` / `MEDIA_FAST_FORWARD` を「ズーム +」に割り当てている。

これは**そのモードに入っている間だけの一時的な意味**であり、論理アクションとして抽象化すべきものではないため、生の keyCode のまま残した。

### `data` パッケージのディレクトリとパッケージ名が一致していない

`SettingsRepository.kt` は `app/src/main/java/com/beeregg2001/komorebi/data/repository/` に置かれているが、パッケージ宣言は `com.beeregg2001.komorebi.data` になっている。import を書くときに引っかかるので注意する。

### キー割り当ては再起動なしで反映される

`rememberVideoPlayerState()` で `KeyBindingRepository.bindings` を Flow のまま購読しているため、設定を変えると即座に反映される。証明書の設定 (`OkHttpClient` が組み立て時点で確定する) とは違い、再起動を促す必要がない。

## 学習UIを作って分かったこと

### ダイアログを開いた決定キーの KeyUp が、そのダイアログに届く

割り当てダイアログは決定キーで開かれる。**その決定キーの KeyUp は、開いた直後のダイアログへ届く。** 何も対策しないと、**押した覚えのない決定キーが即座に割り当てられて閉じる。**

Down と Up が揃ったものだけを受け付けることで、開く操作の Up を読み飛ばせる。

```kotlin
KeyEventType.KeyDown -> sawKeyDown = true
KeyEventType.KeyUp -> if (sawKeyDown) { /* ここで初めて割り当てる */ }
```

### サイドバーが指す FocusRequester に、実際の項目を結び付ける

設定画面のサイドバーは、右キーの移動先を `itemFocusRequesters[カテゴリ番号][0]` としている。

```kotlin
val targetR = itemFocusRequesters.getOrNull(index)?.firstOrNull() ?: FocusRequester.Default
```

新しいカテゴリの中で**独自に `remember` した FocusRequester を使うと、サイドバーの `right` はどこにも付いていないものを指す**ことになり、**右キーで項目側へ入れなくなる。** 先頭の項目だけは呼び出し元から受け取る必要がある。

### カテゴリを足すと既存の番号がずれる

`MainRootScreen` が Gemini API キーの設定へ飛ぶとき、**カテゴリ番号 8（ラボ設定）を直接指定している。** 手前に新しいカテゴリを挿すとここがずれるため、**ラボ設定より後ろへ追加した。**

番号で指し示している箇所がほかにもないか、カテゴリを増やす前に `grep` で確かめる。

## 項目12（フォーカス管理）との関係

backlog には「項目12 と合わせて1本の設計案件として扱うのが効率的」と記していたが、**調査の結果、分けられると判断した。**

理由は適用範囲の節に書いたとおりで、**論理アクション層はナビゲーションキーに触れない**ため、項目12 が整理した `onKeyEvent` の大半とは交わらない。2大プレイヤーの `handleKeyEvent()` という既存の差し込み口に閉じる。

## 検証の方針

自動テストの仕組みがないため、実機とエミュレータでの確認になる。

- **段階2 の完了時点で、既存のメディアキーの挙動が変わっていないこと**を確認する。ここが最も回帰しやすい
- エミュレータでは `adb shell input keyevent <code>` で任意のキーコードを送れる。`KEYCODE_CHANNEL_UP`（166）、`KEYCODE_GUIDE`（172）など、実機のリモコンに無いキーもこれで試せる
- **`adb shell input keyevent KEYCODE_BACK` では `BackHandler` が発火しない**（`event.isTracking()` が立たないため）。戻るキーの確認は実機で行う。詳細は [focus_management.md](focus_management.md) を参照

## 参考

- 次版タスク 項目5: [../planning/next_version_backlog.md](../planning/next_version_backlog.md)
- フォーカス管理: [focus_management.md](focus_management.md)
- 設計日: 2026-12-13
