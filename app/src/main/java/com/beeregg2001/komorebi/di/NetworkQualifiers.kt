package com.beeregg2001.komorebi.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EpgStationClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EpgStationRetrofit

/**
 * 動画ストリーム専用の OkHttpClient。
 *
 * 既定の OkHttpClient は Interceptor がリクエストの scheme/host/port/path を KonomiTV の
 * ベース URL へ書き換えるため、完成形の URL を渡すストリーム再生には流用できない
 * (Mirakurun や EDCB のストリームまで KonomiTV へ向いてしまう)。
 * 証明書検証の設定と Cloudflare Access ヘッダの付与だけを共有し、URL は触らない。
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class StreamClient
