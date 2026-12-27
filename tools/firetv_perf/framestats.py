#!/usr/bin/env python3
"""`dumpsys gfxinfo <pkg> framestats` の出力を、描画の段階ごとの時間に分解する。"""
import sys

STAGES = [
    ("開始の遅れ", "IntendedVsync", "HandleInputStart"),
    ("入力+アニメ(再コンポーズ)", "HandleInputStart", "PerformTraversalsStart"),
    ("測定+配置", "PerformTraversalsStart", "DrawStart"),
    ("描画命令の記録", "DrawStart", "SyncQueued"),
    ("描画スレッド待ち+同期", "SyncQueued", "IssueDrawCommandsStart"),
    ("GPU への命令発行", "IssueDrawCommandsStart", "SwapBuffers"),
    ("画面への受け渡し", "SwapBuffers", "FrameCompleted"),
]


def main(path):
    head, rows = None, []
    for line in open(path):
        f = line.strip().rstrip(",").split(",")
        if f[0] == "Flags":
            head = f
        elif head and len(f) == len(head) and f[0] == "0":
            rows.append(dict(zip(head, map(int, f))))
    print(f"フレーム数: {len(rows)}")
    for name, a, b in STAGES + [("合計", "IntendedVsync", "FrameCompleted")]:
        v = sorted((r[b] - r[a]) / 1e6 for r in rows)
        print(f"{name:<22} p50={v[len(v) // 2]:7.1f}ms p90={v[len(v) * 9 // 10]:7.1f}ms")


if __name__ == "__main__":
    main(sys.argv[1])
