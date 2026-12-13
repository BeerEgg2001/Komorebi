package com.beeregg2001.komorebi.di

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient

/**
 * Composable から OkHttpClient を取り出すための入り口。
 *
 * 動画再生は Media3 の DataSource を Composable (`rememberManagedExoPlayer`) の中で組み立てており、
 * ViewModel ではないため `hiltViewModel()` では依存を受け取れない。
 * ストリームも API と同じ OkHttpClient を通す必要がある (証明書検証の設定を揃えるため) ので、
 * Hilt の EntryPoint 経由で取得する。
 *
 * 経緯は docs/design/tls_trust.md を参照。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface OkHttpEntryPoint {
    @StreamClient
    fun streamOkHttpClient(): OkHttpClient
}
