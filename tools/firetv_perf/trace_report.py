#!/usr/bin/env python3
"""`am profile start --sampling` で取ったトレースから、メインスレッドで時間を使っている処理を集計する。

使い方: trace_report.py <trace ファイル> [表示件数]
"""
import collections
import struct
import sys


def main(path, top=30):
    data = open(path, "rb").read()
    end = data.index(b"*end\n") + 5
    header = data[:end].decode("utf-8", "replace")
    section, threads, methods = None, {}, {}
    for line in header.splitlines():
        if line.startswith("*"):
            section = line
        elif section == "*threads":
            tid, name = line.split("\t", 1)
            threads[int(tid)] = name
        elif section == "*methods":
            f = line.split("\t")
            methods[int(f[0], 16)] = f"{f[1]}.{f[2]}"
    body = data[end:]
    _, version, offset = struct.unpack_from("<4sHH", body)
    size = struct.unpack_from("<H", body, 16)[0] if version >= 3 else (10 if version == 2 else 9)
    main_tid = next(t for t, n in threads.items() if n == "main")

    stack, last = [], None
    exclusive = collections.Counter()
    inclusive = collections.Counter()
    for pos in range(offset, len(body) - size + 1, size):
        tid, value = struct.unpack_from("<HI", body, pos)
        if tid != main_tid:
            continue
        time = struct.unpack_from("<I", body, pos + 6)[0]  # 先頭の時計(スレッド CPU 時間)
        method, action = value & ~3, value & 3
        if last is not None and stack:
            delta = time - last
            exclusive[stack[-1]] += delta
            for m in set(stack):
                inclusive[m] += delta
        last = time
        if action == 0:
            stack.append(method)
        elif stack:
            stack.pop()

    total = sum(exclusive.values()) or 1
    print(f"メインスレッド合計: {total / 1000:.0f} ms")
    for title, counter in (("自身の時間", exclusive), ("呼び先を含む時間", inclusive)):
        print(f"--- {title}")
        for m, t in counter.most_common(top):
            print(f"{t * 100 / total:5.1f}%  {methods.get(m, hex(m))}")
    print("--- アプリのコード(呼び先を含む)")
    for m, t in inclusive.most_common():
        name = methods.get(m, "")
        if name.startswith("com.beeregg2001") and t * 100 / total >= 1:
            print(f"{t * 100 / total:5.1f}%  {name}")


if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 30)
