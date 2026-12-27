#!/bin/bash
# 十字キー操作中の描画性能を測る。画面ごとにアプリを再起動し、同じ手順でキーを送って gfxinfo を集計する。
# 使い方: measure.sh [繰り返し回数]  (ADB_SERIAL で対象端末を指定。既定は emulator-5580)
set -eu
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
SERIAL="${ADB_SERIAL:-emulator-5580}"
PKG=com.beeregg2001.Komorebi
ACT=$PKG/com.beeregg2001.komorebi.MainActivity
OUT="${OUT:-/tmp/firetv_perf}"
mkdir -p "$OUT"
adbs() { "$ADB" -s "$SERIAL" shell "$@" </dev/null; }

U=19; D=20; L=21; R=22

# keys <間隔秒> <キーコード...>
keys() { local i=$1; shift; adbs "for k in $*; do input keyevent \$k; sleep $i; done"; }
rep() { local n=$1 k=$2 i; for ((i = 0; i < n; i++)); do printf '%s ' "$k"; done; }

run() { # run <名前> <タブ番号> <計測するキー列> [計測前に追加で送るキー]
  local name=$1 tab=$2 seq=$3 pre=${4:-}
  adbs am force-stop $PKG
  adbs am start -n $ACT >/dev/null
  sleep "${WAIT:-25}"
  [ "$tab" -gt 0 ] && { keys 2 $(rep "$tab" $R); sleep 6; }
  keys 2 $D
  sleep 3
  [ -n "$pre" ] && { keys 2 $pre; sleep 12; }
  adbs dumpsys gfxinfo $PKG reset >/dev/null
  keys 0.25 $seq
  sleep 2
  adbs dumpsys gfxinfo $PKG >"$OUT/$name.txt"
  "$ADB" -s "$SERIAL" exec-out screencap -p >"$OUT/$name.png"
  awk -v n="$name" '
    /^Total frames rendered:/ {t=$4} /^Janky frames:/ {j=$3; p=$4; gsub(/[()]/,"",p)}
    /^50th percentile:/ {a=$3} /^90th percentile:/ {b=$3} /^95th percentile:/ {c=$3} /^99th percentile:/ {d=$3; exit}
    END {printf "%-6s frames=%-5s janky=%-5s(%s) p50=%s p90=%s p95=%s p99=%s\n", n,t,j,p,a,b,c,d}' "$OUT/$name.txt"
}

HOME_KEYS="$(rep 4 $R) $(rep 4 $L) $D $(rep 4 $R) $D $(rep 3 $R) $U $U $(rep 3 $R) $(rep 3 $L)"
LIVE_KEYS="$(rep 12 $R) $D $(rep 12 $L) $D $(rep 8 $R) $U $U $(rep 6 $R)"
EPG_KEYS="$(rep 12 $D) $(rep 10 $R) $(rep 12 $U) $(rep 8 $L)"

REC_KEYS="$(rep 20 $D) $(rep 10 $U)"

for ((n = 1; n <= ${1:-3}; n++)); do
  echo "== $n 回目"
  run home 0 "$HOME_KEYS"
  run live 1 "$LIVE_KEYS"
  run epg 3 "$EPG_KEYS"
  run record 2 "$REC_KEYS" 23
done
