# mock_konomi_server

Komorebi (Android TVアプリ) の性能試験用に、KonomiTV の REST API を模擬する
サーバーです。**Python3 標準ライブラリのみ**で動作します(依存パッケージなし)。

## 起動

```bash
python3 server.py --port 7700
```

`0.0.0.0:7700` で待受ます(スレッド付き HTTP サーバー)。アプリ側の
KonomiTV サーバー設定に IP とポート 7700 を指定してください。

## 提供エンドポイント

レスポンス形状は `app/src/main/java/com/beeregg2001/komorebi/data/api/KonomiApi.kt`
と `data/model/` 配下のデータクラス(@SerializedName 準拠)、および
`data/repository/KonomiRepository.kt` の呼び出し方に合わせています。
日時はすべて JST の ISO-8601 (`2026-12-27T10:00:00+09:00`) 形式です。

| メソッド | パス | 内容 |
|---|---|---|
| GET | `/api/channels` | 地デジ(GR)30局 / BS 30局 / CS 20局。現在・次の番組つき(現在時刻基準で生成) |
| GET | `/api/programs/timetable` | `start_time` / `end_time` (ISO-8601) / `channel_type` / `pinned_channel_ids` に対応。全局の番組を 15〜60 分刻みで生成 |
| GET | `/api/videos` | 録画 3000 件。`page` でページング(既定 30 件/ページ、`limit` で変更可) |
| GET | `/api/videos/search` | `query` でタイトル部分一致検索、`page` でページング |
| GET | `/api/videos/{id}` | 個別の録画番組詳細 (id 1〜3000) |
| GET | `/api/histories` | 視聴履歴 20 件 |
| POST | `/api/histories` | 再生位置の更新(204 を返すだけ) |
| GET | `/api/users/me` | モックユーザーとピン留め局 |
| GET | `/api/recording/reservations` | 予約 30 件 |
| GET | `/api/recording/conditions` | 自動予約条件 10 件 |
| GET | `/api/mylists` | マイリスト 10 件 |
| GET | `/api/channels/{display_channel_id}/logo` | 局ロゴ(単色 PNG、`UrlBuilder.getKonomiTvLogoUrl` 準拠) |
| GET | `/api/videos/{id}/thumbnail` | サムネイル PNG(`UrlBuilder.getThumbnailUrl` 準拠) |
| GET | `/api/videos/{id}/thumbnail/tiled` | タイル状サムネイル PNG(`getTiledThumbnailUrl` 準拠) |

その他、アプリが呼ぶ可能性のある以下も簡易対応しています:
PUT `/api/streams/video/{id}/{quality}/keep-alive`、
POST/PUT/DELETE `/api/recording/reservations[/{id}]`、
POST/PUT/DELETE `/api/recording/conditions[/{id}]`。

未対応のパスは 404 を返し、そのパスを標準出力に記録します
(`[404] GET /...` 形式)。

## 実装メモ

- PNG は `zlib` + `struct` でその場で生成(外部画像ファイル不要)。
- 録画番組は決定論的乱数で生成し初回アクセス時にキャッシュ。
- 未対応のクエリや不正な日付は現在時刻ベースの既定値にフォールバック。
