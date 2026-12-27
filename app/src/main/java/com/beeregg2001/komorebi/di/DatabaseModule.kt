package com.beeregg2001.komorebi.di

import android.content.Context
import androidx.room.Room
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.dao.AiSeriesDictionaryDao
import com.beeregg2001.komorebi.data.local.dao.LastChannelDao
import com.beeregg2001.komorebi.data.local.dao.WatchHistoryDao
import com.beeregg2001.komorebi.data.local.dao.EpgCacheDao // ★復元
import com.beeregg2001.komorebi.data.local.dao.RecordedProgramDao
import com.beeregg2001.komorebi.data.local.dao.SyncMetaDao
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recorded_programs_series_id ON recorded_programs (series_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recorded_programs_video_duration ON recorded_programs (video_duration)")
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context
    ): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, "komorebi.db")
            // インデックス追加だけなので、視聴履歴などを消さないよう明示的に移行する
            .addMigrations(MIGRATION_15_16)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideWatchHistoryDao(database: AppDatabase): WatchHistoryDao {
        return database.watchHistoryDao()
    }

    @Provides
    fun provideLastChannelDao(database: AppDatabase): LastChannelDao {
        return database.lastChannelDao()
    }

    // ★復元: EPGキャッシュ用のDaoのProvide
    @Provides
    fun provideEpgCacheDao(database: AppDatabase): EpgCacheDao {
        return database.epgCacheDao()
    }

    // 同期エンジン用のDaoのProvide
    @Provides
    fun provideRecordedProgramDao(database: AppDatabase): RecordedProgramDao {
        return database.recordedProgramDao()
    }

    @Provides
    fun provideSyncMetaDao(database: AppDatabase): SyncMetaDao {
        return database.syncMetaDao()
    }

    // AI辞書用のDaoのProvide
    @Provides
    fun provideAiSeriesDictionaryDao(database: AppDatabase): AiSeriesDictionaryDao {
        return database.aiSeriesDictionaryDao()
    }
}