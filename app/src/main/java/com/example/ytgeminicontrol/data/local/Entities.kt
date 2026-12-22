package com.example.ytgeminicontrol.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "video_cache",
    indices = [Index(value = ["cachedAtMs"])]
)
data class VideoCacheEntity(
    @PrimaryKey
    val cacheKey: String,
    val title: String,
    val channel: String,
    val allow: Boolean,
    val category: String,
    val reason: String,
    val cachedAtMs: Long
)

@Entity(tableName = "daily_watch_stats")
data class DailyWatchStatsEntity(
    @PrimaryKey
    val date: String,
    val educationSeconds: Long = 0L,
    val entertainmentSeconds: Long = 0L,
    val blockedCount: Int = 0,
    val shortFormSeconds: Long = 0L
)

@Entity(
    tableName = "channel_rules",
    indices = [Index(value = ["ruleType"])]
)
data class ChannelRuleEntity(
    @PrimaryKey
    val channelNormalized: String,
    val displayName: String,
    val ruleType: String,
    val createdAtMs: Long
)

@Entity(
    tableName = "watch_log",
    indices = [Index(value = ["timestampMs"])]
)
data class WatchLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val channel: String,
    val category: String,
    val allowed: Boolean,
    val reason: String,
    val source: String,
    val timestampMs: Long
)
