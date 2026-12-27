#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
KonomiTV API 模擬サーバー (Komorebi Android TVアプリ 性能試験用)

標準ライブラリのみで動作する。レスポンス形状は以下の実コードに準拠:
  - app/.../data/api/KonomiApi.kt          (エンドポイント定義)
  - app/.../data/model/*.kt                (Gson @SerializedName 付きデータクラス)
  - app/.../common/UrlBuilder.kt           (ロゴ/サムネイルURLのパス)
  - app/.../data/repository/KonomiRepository.kt (呼び出し側)

起動: python3 server.py --port 7700
"""

import argparse
import json
import random
import re
import struct
import sys
import zlib
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

# =====================================================================
# 共通ユーティリティ
# =====================================================================

# JST とみなす固定タイムゾーン (アプリ側は ISO_OFFSET_DATE_TIME で送信してくる)
JST = timezone(timedelta(hours=9))


def now():
    """現在時刻 (JST)"""
    return datetime.now(JST)


def fmt(dt):
    """アプリ側 OffsetDateTime.parse に対応する ISO-8601 文字列に変換"""
    return dt.astimezone(JST).isoformat(timespec="seconds")


# =====================================================================
# 小さな PNG 生成 (zlib + struct のみ)
# =====================================================================

_PNG_CHUNK_TYPES = {}


def _png_chunk(tag, data):
    """PNG チャンク (長さ + タイプ + データ + CRC) を組み立てる"""
    return (
        struct.pack(">I", len(data))
        + tag
        + data
        + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    )


def make_png(width, height, rgb):
    """単色 (rgb タプル) の小さな PNG をバイト列で生成する"""
    raw = bytearray()
    scanline = bytes(rgb) * width
    for _ in range(height):
        raw.append(0)  # フィルタタイプ 0 (None)
        raw += scanline
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)  # 8bit RGB
    return (
        b"\x89PNG\r\n\x1a\n"
        + _png_chunk(b"IHDR", ihdr)
        + _png_chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + _png_chunk(b"IEND", b"")
    )


# =====================================================================
# チャンネル / 番組データの生成
# =====================================================================

GR_NAMES = [
    "NHK G総合", "NHK E教育", "日本テレビ", "テレビ朝日", "TBS",
    "テレビ東京", "フジテレビ", "TBS1", "NHK BS1", "日テレ24",
    "テレ朝NEWS", "TBS NEWS24", "フジNEWS", "テレ東NEWS", "QVC",
    "ショップチャンネル", "ホームドラマ", "キッズステーション", "日曜洋画", "ミステリーZ",
    "ドキュメント72", "時代劇CH", "スポーツLIVE", "映画CH", "アニメZ",
    "旅と食", "音楽CH", "バラエティZ", "情報LIVE", "地域NEWS",
]
BS_NAMES = [
    "NHK BS1", "NHK BSプレミアム", "BS日テレ", "BS朝日", "BS-TBS",
    "BSJapanext", "BSフジ", "WOWOWプライム", "WOWOWライブ", "WOWOWシネマ",
    "STAR1", "STAR2", "BS11", "BSテレ東", "BS12",
    "BS松竹東急", "BSよしもと", "BBC Earth", "Discovery BS", "NHK BS2",
    "GHQ", "日経BS", "フジBS2", "TBS BS2", "テレ朝BS",
    "アニマックスBS", "キッズBS", "スポーツBS", "旅BS", "音楽BS",
]
CS_NAMES = [
    "日テレNEWS24", "AT-X", "QTEL", "GaSp", "Music Japan TV",
    "日テレ2", "テレ朝2", "TBS2", "テレ東2", "フジ2",
    "キッズステーション2", "ディスカバリー", "NationalGeo", "History", "BBC News",
    "CNN", "フューチャーTV", "エンタメ1", "スポーツ1", "ドラマCS",
]

PROGRAM_TITLES = [
    "ニュースゼロ", "報道スタジアム", "密着ドキュメント", "週刊ニュース",
    "ごほうび映画", "ミステリー夜想曲", "アニメタイムズ", "クイズレ！",
    "旅の記録", "料理の鉄人", "音楽の夜", "バラエティ大集合",
    "朝生ニュース", "社会焦点", "発掘！歴史", "世界を股に",
    "全国ロードショー", "笑撃ホームラン", "職人魂", "テレポート",
]

GENRES = [
    (1, "ニュース・報道"), (9, "スポーツ"), (15, "情報・ワイドショー"),
    (23, "ドラマ"), (24, "アニメ"), (2, "映画"), (12, "音楽"),
]

# 局タイプごとの設定: (タイプ名, network_id, 局数名)
CHANNEL_GROUPS = [
    ("GR", 1, GR_NAMES),   # 地デジ 30 局
    ("BS", 2, BS_NAMES),   # BS 30 局
    ("CS", 3, CS_NAMES),   # CS 20 局
]

# チャンネル定義を一度だけ生成してキャッシュする (起動時基準)
_START_TIME = now()


def build_channels():
    """全チャンネル定義 (表示順・番号・各種ID) を生成する"""
    channels = []
    remocon = 100
    for ctype, nid, names in CHANNEL_GROUPS:
        for i, name in enumerate(names):
            display_id = f"{ctype}{i + 1:03d}"
            channels.append({
                "type": ctype,
                "network_id": nid,
                "service_id": nid * 1000 + i + 1,
                "transport_stream_id": 1 + i,
                "id": f"Mirakurun_{nid}_{nid * 1000 + i + 1}",
                "display_channel_id": display_id,
                "name": name,
                "channel_number": str(i + 1),
                "remocon_id": remocon,
                "logo_color": (30 + i * 7 % 200, 60 + i * 11 % 160, 120 + i * 5 % 130),
            })
            remocon += 1
    return channels


CHANNELS = build_channels()
CHANNEL_BY_DISPLAY = {c["display_channel_id"]: c for c in CHANNELS}


def make_program(ch, offset_min, rng):
    """ch 局の offset_min 分後開始の番組を 1 件生成する"""
    major, mid = rng.choice(GENRES)
    duration = rng.choice([30, 30, 60, 60, 60, 90, 120])
    start = _START_TIME + timedelta(minutes=offset_min)
    end = start + timedelta(minutes=duration)
    title = rng.choice(PROGRAM_TITLES)
    pid = f"{ch['display_channel_id']}_{int(start.timestamp())}"
    return {
        "id": pid,
        "title": f"{title} ({ch['name']})",
        "description": f"{ch['name']}で放送の模擬番組です。性能試験用のダミー説明文。",
        "detail": {"番組内容": "模擬番組の内容説明", "出演者": "模擬出演者"},
        "start_time": fmt(start),
        "end_time": fmt(end),
        "duration": duration * 60,
        "genres": [{"major": str(major), "middle": mid}],
        "video_resolution": "1080i",
    }


def programs_for_channel(ch, from_dt, to_dt):
    """指定期間 [from_dt, to_dt) を 15〜60 分刻みの番組で埋める"""
    rng = random.Random(hash(ch["display_channel_id"]) & 0xFFFF)
    # 期間の先頭より十分前に開始した番組から生成し、期間を跨ぐ番組も含める
    t = from_dt - timedelta(minutes=120)
    out = []
    while t < to_dt:
        prog = make_program(ch, int((t - _START_TIME).total_seconds() // 60), rng)
        out.append(prog)
        t = datetime.fromisoformat(prog["end_time"])
    return out


def current_and_following(ch):
    """現在と次の番組を返す (現在時刻基準)"""
    rng = random.Random((hash(ch["display_channel_id"]) & 0xFFFF) + 1)
    # 現在時刻の直前開始の番組を特定するため、数時間前さかのぼって生成する
    cur = None
    t = _START_TIME - timedelta(minutes=180)
    while t < _START_TIME + timedelta(minutes=1):
        prog = make_program(ch, int((t - _START_TIME).total_seconds() // 60), rng)
        if datetime.fromisoformat(prog["start_time"]) <= _START_TIME:
            cur = prog
        else:
            break
        t = datetime.fromisoformat(prog["end_time"])
    following = None
    if cur is not None:
        following = make_program(ch, int((datetime.fromisoformat(cur["end_time"]) - _START_TIME).total_seconds() // 60), rng)
    return cur, following


def channel_json(ch):
    """ChannelApiResponse 内の Channel オブジェクトを組み立てる"""
    cur, fol = current_and_following(ch)
    return {
        "id": ch["id"],
        "display_channel_id": ch["display_channel_id"],
        "name": ch["name"],
        "channel_number": ch["channel_number"],
        "network_id": ch["network_id"],
        "service_id": ch["service_id"],
        "transport_stream_id": ch["transport_stream_id"],
        "type": ch["type"],
        "is_watchable": True,
        "is_subchannel": False,
        "is_display": True,
        "program_present": cur,
        "program_following": fol,
        "remocon_id": ch["remocon_id"],
        "jikkyo_force": (ch["service_id"] * 37) % 900 + 1,
    }


# =====================================================================
# 録画番組データの生成 (3000 件)
# =====================================================================

TOTAL_VIDEOS = 3000


def video_json(vid):
    """RecordedProgram 1 件分を組み立てる (決定論的)"""
    rng = random.Random(vid)
    ch = rng.choice(CHANNELS)
    start = now() - timedelta(minutes=rng.randint(60, 60 * 24 * 90))
    duration = rng.choice([30, 60, 90, 120]) * 60
    end = start + timedelta(seconds=duration)
    major, mid = rng.choice(GENRES)
    title = rng.choice(PROGRAM_TITLES)
    series = rng.choice(PROGRAM_TITLES).split(" ")[0]
    is_episodic = rng.random() < 0.4
    return {
        "id": vid,
        "title": f"{title} ({ch['name']})",
        "seriesName": series if is_episodic else None,
        "isEpisodic": is_episodic,
        "description": "性能試験用の模擬録画番組です。",
        "detail": {"番組内容": "模擬録画の内容"},
        "start_time": fmt(start),
        "end_time": fmt(end),
        "duration": float(duration),
        "is_partially_recorded": rng.random() < 0.1,
        "channel": {
            "id": ch["id"],
            "network_id": ch["network_id"],
            "service_id": ch["service_id"],
            "display_channel_id": ch["display_channel_id"],
            "type": ch["type"],
            "name": ch["name"],
            "channel_number": ch["channel_number"],
        },
        "recorded_video": {
            "id": vid,
            "status": "RecordingComplete",
            "file_path": f"/mnt/rec/{ch['type']}/{vid:05d}.mpegts",
            "recording_start_time": fmt(start),
            "recording_end_time": fmt(end),
            "duration": float(duration),
            "container_format": "mpegts",
            "video_codec": "h264",
            "audio_codec": "aac",
            "has_key_frames": True,
            "thumbnail_info": {
                "version": 2,
                "tile": {
                    "image_width": 640,
                    "image_height": 360,
                    "tile_width": 160,
                    "tile_height": 90,
                    "column_count": 4,
                    "row_count": 3,
                    "interval_sec": float(duration) / 12.0,
                    "total_tiles": 12,
                },
            },
        },
        "genres": [{"major": str(major), "middle": mid}],
        "isRecording": False,
        "playbackPosition": 0.0,
        "directThumbnailUrl": f"/api/videos/{vid}/thumbnail",
        "seriesId": vid // 10 if is_episodic else None,
        "episodeNumber": float(rng.randint(1, 100)) if is_episodic else None,
        "episodeLabel": f"第{rng.randint(1, 100)}話" if is_episodic else None,
        "episodeTitle": f"第{rng.randint(1, 100)}話 {rng.choice(PROGRAM_TITLES)}" if is_episodic else None,
        "airType": "録画",
        "primary_audio_type": "AAC",
        "primary_audio_language": "jpn",
        "secondary_audio_type": None,
        "secondary_audio_language": None,
    }


# 録画番組はリクエストごとに再生成しても安価だが、検索など反復利用があるため
# 初回アクセス時にキャッシュする
_VIDEO_CACHE = {}


def get_video(vid):
    if vid not in _VIDEO_CACHE:
        _VIDEO_CACHE[vid] = video_json(vid)
    return _VIDEO_CACHE[vid]


# =====================================================================
# 予約 / 自動予約条件 / 履歴 / マイリスト
# =====================================================================

def reservation_json(rid):
    """ReserveItem 1 件分を組み立てる"""
    rng = random.Random(90000 + rid)
    ch = rng.choice(CHANNELS)
    start = now() + timedelta(hours=rng.randint(1, 72))
    duration = rng.choice([30, 60, 90]) * 60
    end = start + timedelta(seconds=duration)
    major, mid = rng.choice(GENRES)
    return {
        "id": rid,
        "channel": {
            "id": ch["id"],
            "network_id": ch["network_id"],
            "service_id": ch["service_id"],
            "channel_number": ch["channel_number"],
            "display_channel_id": ch["display_channel_id"],
            "type": ch["type"],
            "name": ch["name"],
        },
        "program": {
            "id": f"{ch['display_channel_id']}_{int(start.timestamp())}",
            "title": f"{rng.choice(PROGRAM_TITLES)} ({ch['name']})",
            "description": "模擬予約番組です。",
            "start_time": fmt(start),
            "end_time": fmt(end),
            "duration": duration,
            "genres": [{"major": str(major), "middle": mid}],
            "detail": {"番組内容": "模擬予約の内容"},
            "is_free": True,
            "video_type": "MPEG2-TS",
            "primary_audio_type": "AAC",
            "primary_audio_sampling_rate": "48000",
        },
        "is_recording_in_progress": False,
        "recording_availability": "Pending",
        "comment": f"模擬予約コメント {rid}",
        "estimated_recording_file_size": rng.randint(1, 8) * 1024 * 1024 * 512,
        "record_settings": {
            "is_enabled": True,
            "priority": 3,
            "recording_folders": ["/mnt/rec"],
            "recording_start_margin": 0,
            "recording_end_margin": 0,
            "recording_mode": "SpecifiedService",
            "caption_recording_mode": "Default",
            "data_broadcasting_recording_mode": "Default",
            "post_recording_mode": "Default",
            "post_recording_bat_file_path": None,
            "is_event_relay_follow_enabled": True,
            "is_exact_recording_enabled": False,
            "is_oneseg_separate_output_enabled": False,
            "is_sequential_recording_in_single_file_enabled": False,
            "forced_tuner_id": 0,
        },
    }


def condition_json(cid):
    """ReservationCondition 1 件分を組み立てる"""
    return {
        "id": cid,
        "reservation_count": cid * 3,
        "program_search_condition": {
            "is_enabled": True,
            "keyword": f"模擬キーワード{cid}",
            "exclude_keyword": "",
            "note": f"自動予約条件 {cid}",
            "is_title_only": False,
            "is_case_sensitive": False,
            "is_fuzzy_search_enabled": False,
            "is_regex_search_enabled": False,
            "service_ranges": [
                {"network_id": 1, "transport_stream_id": 1, "service_id": 1001}
            ],
            "genre_ranges": [{"major": "23", "middle": "ドラマ"}],
            "is_exclude_genre_ranges": False,
            "date_ranges": [
                {"start_day_of_week": 1, "start_hour": 19, "start_minute": 0,
                 "end_day_of_week": 5, "end_hour": 23, "end_minute": 0}
            ],
            "is_exclude_date_ranges": False,
            "duration_range_min": 25,
            "duration_range_max": 65,
            "broadcast_type": "FreeOnly",
            "duplicate_title_check_scope": "SameChannelOnly",
            "duplicate_title_check_period_days": 6,
        },
        "record_settings": {
            "is_enabled": True,
            "priority": 3,
            "recording_folders": [
                {"recording_folder_path": "/mnt/rec",
                 "recording_file_name_template": None,
                 "is_oneseg_separate_recording_folder": False}
            ],
            "recording_start_margin": 0,
            "recording_end_margin": 0,
            "recording_mode": "SpecifiedService",
            "caption_recording_mode": "Default",
            "data_broadcasting_recording_mode": "Default",
            "post_recording_mode": "Default",
            "post_recording_bat_file_path": None,
            "is_event_relay_follow_enabled": True,
            "is_exact_recording_enabled": False,
            "is_oneseg_separate_output_enabled": False,
            "is_sequential_recording_in_single_file_enabled": False,
            "forced_tuner_id": None,
        },
    }


def program_json(pid, ch):
    """KonomiProgram (マイリスト/履歴の program フィールド) を組み立てる"""
    start = now() - timedelta(hours=int(pid) % 48 + 1)
    return {
        "id": pid,
        "title": f"{PROGRAM_TITLES[int(pid) % len(PROGRAM_TITLES)]} ({ch['name']})",
        "description": "模擬番組です。",
        "detail": {"番組内容": "模擬履歴の番組内容"},
        "start_time": fmt(start),
        "end_time": fmt(start + timedelta(minutes=30)),
        "channel_id": ch["display_channel_id"],
    }


def history_json(idx):
    """KonomiHistoryProgram 1 件分を組み立てる"""
    ch = CHANNELS[idx % len(CHANNELS)]
    vid = 1 + idx
    return {
        "program": program_json(str(50000 + idx), ch),
        "playback_position": round((idx % 7) * 137.5, 1),
        "last_watched_at": fmt(now() - timedelta(hours=idx * 3 + 1)),
        "videoId": vid,
        "tileColumns": 4,
        "tileRows": 3,
        "tileInterval": 10.0,
        "tileWidth": 160,
        "tileHeight": 90,
    }


# =====================================================================
# HTTP ハンドラ
# =====================================================================

# ロゴ・サムネイルの単色 PNG (起動時に生成して使い回す)
LOGO_PNG = make_png(96, 96, (240, 240, 240))
LOGO_COLOR_PNGS = {c["display_channel_id"]: make_png(96, 96, c["logo_color"]) for c in CHANNELS}
THUMB_PNG = make_png(160, 90, (40, 80, 140))
TILED_PNG = make_png(640, 270, (20, 40, 90))


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "MockKonomi/1.0"

    # --- 出力ヘルパ ---

    def send_json(self, obj, status=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def send_png(self, data):
        self.send_response(200)
        self.send_header("Content-Type", "image/png")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def send_empty(self, status=204):
        self.send_response(status)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def log_message(self, fmt, *args):
        # 標準のアクセスログは冗長なので抑止し、404 のみ do_* 側で記録する
        pass

    # --- GET ---

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        qs = parse_qs(parsed.query)

        # --- 画像 (UrlBuilder のパスに準拠) ---
        m = re.fullmatch(r"/api/channels/([^/]+)/logo", path)
        if m:
            cid = m.group(1)
            self.send_png(LOGO_COLOR_PNGS.get(cid, LOGO_PNG))
            return
        m = re.fullmatch(r"/api/videos/(\d+)/thumbnail/tiled", path)
        if m:
            self.send_png(TILED_PNG)
            return
        m = re.fullmatch(r"/api/videos/(\d+)/thumbnail", path)
        if m:
            self.send_png(THUMB_PNG)
            return

        # --- チャンネル一覧 ---
        if path == "/api/channels":
            resp = {}
            for ctype, _nid, _names in CHANNEL_GROUPS:
                resp[ctype] = [channel_json(c) for c in CHANNELS if c["type"] == ctype]
            #の他キーは空配列ではなく省略 (Kotlin 側は null 許容)
            self.send_json(resp)
            return

        # --- EPG 番組表 ---
        if path == "/api/programs/timetable":
            self.handle_timetable(qs)
            return

        # --- 録画番組一覧 ---
        if path == "/api/videos":
            limit = int(qs.get("limit", ["30"])[0])
            page = int(qs.get("page", ["1"])[0])
            order = qs.get("order", ["desc"])[0]
            limit = max(1, min(limit, TOTAL_VIDEOS))
            ids = list(range(1, TOTAL_VIDEOS + 1))
            if order == "asc":
                ids.reverse()
            start = (max(page, 1) - 1) * limit
            sel = ids[start:start + limit]
            self.send_json({
                "total": TOTAL_VIDEOS,
                "recorded_programs": [get_video(v) for v in sel],
            })
            return

        # --- 録画番組検索 ---
        if path == "/api/videos/search":
            keyword = qs.get("query", [""])[0]
            page = int(qs.get("page", ["1"])[0])
            matched = [v for v in range(1, TOTAL_VIDEOS + 1)
                       if keyword and keyword in get_video(v)["title"]]
            start = (max(page, 1) - 1) * 30
            sel = matched[start:start + 30]
            self.send_json({
                "total": len(matched),
                "recorded_programs": [get_video(v) for v in sel],
            })
            return

        # --- 録画番組詳細 ---
        m = re.fullmatch(r"/api/videos/(\d+)", path)
        if m:
            vid = int(m.group(1))
            if 1 <= vid <= TOTAL_VIDEOS:
                self.send_json(get_video(vid))
            else:
                self.send_json({"error": "not found"}, 404)
            return

        # --- 視聴履歴 ---
        if path == "/api/histories":
            self.send_json([history_json(i) for i in range(20)])
            return

        # --- ユーザー ---
        if path == "/api/users/me":
            self.send_json({
                "id": 1,
                "name": "mock-user",
                "pinned_channel_ids": ["GR001", "BS001", "CS001"],
            })
            return

        # --- 予約一覧 ---
        if path == "/api/recording/reservations":
            items = [reservation_json(i) for i in range(1, 31)]
            self.send_json({"total": len(items), "reservations": items})
            return

        # --- 自動予約条件一覧 ---
        if path == "/api/recording/conditions":
            items = [condition_json(i) for i in range(1, 11)]
            self.send_json({"total": len(items), "reservation_conditions": items})
            return

        # --- マイリスト ---
        if path == "/api/mylists":
            self.send_json([program_json(str(60000 + i), CHANNELS[i % len(CHANNELS)])
                            for i in range(10)])
            return

        # --- 未対応パス: 404 + 標準出力に記録 ---
        print(f"[404] {self.command} {path}", flush=True)
        self.send_json({"error": "not found", "path": path}, 404)

    # --- EPG 番組表ハンドラ ---

    def handle_timetable(self, qs):
        # start_time / end_time は ISO_OFFSET_DATE_TIME 想定。失敗時は現在±1日
        try:
            start = datetime.fromisoformat(qs["start_time"][0]) if "start_time" in qs else now()
        except ValueError:
            start = now()
        try:
            end = datetime.fromisoformat(qs["end_time"][0]) if "end_time" in qs else now() + timedelta(days=1)
        except ValueError:
            end = now() + timedelta(days=1)
        if end <= start:
            end = start + timedelta(hours=1)

        ctype = qs.get("channel_type", [None])[0]
        pinned = qs.get("pinned_channel_ids", [None])[0]

        channels = CHANNELS
        if ctype:
            channels = [c for c in channels if c["type"] == ctype]
        if pinned:
            wanted = {p.strip() for p in pinned.split(",") if p.strip()}
            channels = [c for c in channels if c["display_channel_id"] in wanted]

        wrappers = []
        for ch in channels:
            programs = programs_for_channel(ch, start, end)
            wrappers.append({
                "channel": {
                    "id": ch["id"],
                    "display_channel_id": ch["display_channel_id"],
                    "network_id": ch["network_id"],
                    "service_id": ch["service_id"],
                    "transport_stream_id": ch["transport_stream_id"],
                    "remocon_id": ch["remocon_id"],
                    "channel_number": ch["channel_number"],
                    "type": ch["type"],
                    "name": ch["name"],
                    "jikkyo_force": (ch["service_id"] * 37) % 900 + 1,
                    "is_subchannel": False,
                    "is_radiochannel": False,
                    "is_watchable": True,
                },
                "programs": [self._epg_program(ch, p) for p in programs],
            })
        self.send_json({"channels": wrappers})

    @staticmethod
    def _epg_program(ch, p):
        """Channel 用 Program → EpgProgram 変換"""
        return {
            "id": p["id"],
            "channel_id": ch["display_channel_id"],
            "network_id": ch["network_id"],
            "service_id": ch["service_id"],
            "event_id": hash(p["id"]) & 0x7FFFFFFF,
            "title": p["title"],
            "description": p["description"],
            "extended": None,
            "detail": p["detail"],
            "start_time": p["start_time"],
            "end_time": p["end_time"],
            "duration": p["duration"],
            "is_free": True,
            "genres": p["genres"],
            "video_type": "MPEG2-TS",
            "audio_type": "AAC",
            "audio_sampling_rate": "48000",
        }

    # --- POST / PUT / DELETE ---

    def do_POST(self):
        parsed = urlparse(self.path)
        path = parsed.path
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b""

        if path == "/api/histories":
            # 再生位置の更新: レスポンス本体は使われないので 204
            self.send_empty(204)
            return
        if path == "/api/recording/reservations":
            self.send_json({"id": 1000, "success": True}, 201)
            return
        if path == "/api/recording/conditions":
            self.send_json({"id": 1000, "success": True}, 201)
            return

        print(f"[404] {self.command} {path}", flush=True)
        self.send_json({"error": "not found", "path": path}, 404)

    def do_PUT(self):
        parsed = urlparse(self.path)
        path = parsed.path
        length = int(self.headers.get("Content-Length") or 0)
        if length:
            self.rfile.read(length)

        m = re.fullmatch(r"/api/streams/video/(\d+)/([^/]+)/keep-alive", path)
        if m:
            self.send_empty(204)
            return
        m = re.fullmatch(r"/api/recording/reservations/(\d+)", path)
        if m:
            self.send_empty(204)
            return
        m = re.fullmatch(r"/api/recording/conditions/(\d+)", path)
        if m:
            self.send_json(condition_json(int(m.group(1))))
            return

        print(f"[404] {self.command} {path}", flush=True)
        self.send_json({"error": "not found", "path": path}, 404)

    def do_DELETE(self):
        parsed = urlparse(self.path)
        path = parsed.path
        if re.fullmatch(r"/api/recording/reservations/\d+", path):
            self.send_empty(204)
            return
        if re.fullmatch(r"/api/recording/conditions/\d+", path):
            self.send_empty(204)
            return

        print(f"[404] {self.command} {path}", flush=True)
        self.send_json({"error": "not found", "path": path}, 404)


# =====================================================================
# エントリポイント
# =====================================================================

def main():
    ap = argparse.ArgumentParser(description="KonomiTV API 模擬サーバー")
    ap.add_argument("--port", type=int, default=7700, help="待受ポート (既定 7700)")
    args = ap.parse_args()

    server = ThreadingHTTPServer(("0.0.0.0", args.port), Handler)
    print(f"Mock KonomiTV server listening on 0.0.0.0:{args.port}", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
        print("server stopped", flush=True)


if __name__ == "__main__":
    main()
