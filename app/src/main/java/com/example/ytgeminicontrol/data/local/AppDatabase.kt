package com.example.ytgeminicontrol.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        VideoCacheEntity::class,
        DailyWatchStatsEntity::class,
        ChannelRuleEntity::class,
        WatchLogEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        const val DATABASE_NAME = "yt_gemini_control.db"
    }
}
