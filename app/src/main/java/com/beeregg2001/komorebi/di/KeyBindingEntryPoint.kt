package com.beeregg2001.komorebi.di

import com.beeregg2001.komorebi.data.keybinding.KeyBindingRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Composable から [KeyBindingRepository] を取り出すための入り口。
 *
 * キー割り当ては `rememberVideoPlayerState()` のような Composable の中で読み込む必要があり、
 * ViewModel ではないため `hiltViewModel()` では受け取れない。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface KeyBindingEntryPoint {
    fun keyBindingRepository(): KeyBindingRepository
}
