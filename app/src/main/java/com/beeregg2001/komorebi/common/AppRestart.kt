package com.beeregg2001.komorebi.common

import android.content.Context
import android.content.Intent

/**
 * アプリを再起動する。
 *
 * 通信まわりの設定 (証明書検証など) は OkHttpClient を組み立てる時点で決まるため、
 * 変更しても作り直されるまで反映されない。利用者に手動での再起動をお願いするより、
 * その場で再起動できたほうが親切なので用意している。
 *
 * 呼ぶ前に、設定の保存が完了していることを必ず確かめること。
 * DataStore への書き込み中にプロセスを落とすと、変更が失われる。
 */
fun restartApp(context: Context) {
    val pm = context.packageManager
    // ★ 重要: Android TV 向けのこのアプリは LEANBACK_LAUNCHER しか持たず、
    // LAUNCHER カテゴリを探す getLaunchIntentForPackage() は null を返す。
    // Leanback 側を先に見ること。両方取れなければ何もしない。
    val intent = pm.getLeanbackLaunchIntentForPackage(context.packageName)
        ?: pm.getLaunchIntentForPackage(context.packageName)
        ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(intent)
    // Application の終了処理を走らせてからプロセスを終える。
    Runtime.getRuntime().exit(0)
}
