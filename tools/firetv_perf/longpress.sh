#!/bin/bash
# 十字キーの長押しを再現し、入力がどれだけ遅れて処理されるかを調べる。
# 使い方: longpress.sh <入力デバイス> <Linux キーコード(下=108 右=106)> <押す秒数>
set -eu
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
SERIAL="${ADB_SERIAL:-emulator-5580}"
"$ADB" -s "$SERIAL" shell "sendevent $1 1 $2 1; sendevent $1 0 0 0; sleep $3; sendevent $1 1 $2 0; sendevent $1 0 0 0" </dev/null
