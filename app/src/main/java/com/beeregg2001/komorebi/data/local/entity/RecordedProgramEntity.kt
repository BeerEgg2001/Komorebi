package com.beeregg2001.komorebi.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.beeregg2001.komorebi.data.model.EpgGenre

@Entity(
    tableName = "recorded_programs",
    indices = [
        Index(value = ["channel_id", "start_time"]),
        Index(value = ["start_time"]),
        Index(value = ["title"]),
        Index(value = ["series_name"]),
        Index(value = ["series_id"]),
        Index(value = ["video_duration"])
    ]
)
data class RecordedProgramEntity(
    @PrimaryKey
    val id: Int,
    val title: String,
    @ColumnInfo(name = "series_name") val seriesName: String = "",
    @ColumnInfo(name = "is_episodic") val isEpisodic: Boolean = false,
    @ColumnInfo(name = "start_time") val startTime: String,
    @ColumnInfo(name = "end_time") val endTime: String,
    // ★descriptionを削除しました
    @ColumnInfo(name = "video_duration") val videoDuration: Double,
    @ColumnInfo(name = "has_key_frames") val hasKeyFrames: Boolean,
    @ColumnInfo(name = "is_recording") val isRecording: Boolean,
    @ColumnInfo(name = "playback_position") val playbackPosition: Double,
    @ColumnInfo(name = "channel_id") val channelId: String?,
    @ColumnInfo(name = "channel_type") val channelType: String?,
    @ColumnInfo(name = "channel_name") val channelName: String?,
    val genres: List<EpgGenre>?,
    @ColumnInfo(name = "tile_columns") val tileColumns: Int? = null,
    @ColumnInfo(name = "tile_rows") val tileRows: Int? = null,
    @ColumnInfo(name = "tile_interval") val tileInterval: Double? = null,
    @ColumnInfo(name = "tile_width") val tileWidth: Int? = null,
    @ColumnInfo(name = "tile_height") val tileHeight: Int? = null,
    // ★ 追加: データベースのカラムとしてサムネイルURLを永続化
    @ColumnInfo(name = "direct_thumbnail_url") val directThumbnailUrl: String? = null,
    @ColumnInfo(name = "api_thumbnail_url") val apiThumbnailUrl: String? = null,
    @ColumnInfo(name = "series_id") val seriesId: Int? = null,
    @ColumnInfo(name = "episode_number") val episodeNumber: Double? = null,
    @ColumnInfo(name = "episode_label") val episodeLabel: String? = null,
    @ColumnInfo(name = "episode_title") val episodeTitle: String? = null,
    @ColumnInfo(name = "air_type") val airType: String? = null
)