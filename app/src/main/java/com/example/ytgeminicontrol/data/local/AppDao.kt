package com.example.ytgeminicontrol.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {

    // --- Video Classification Cache ---
    @Query("SELECT * FROM video_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getCachedClassification(cacheKey: String): VideoCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedClassification(entity: VideoCacheEntity)

    @Query("DELETE FROM video_cache WHERE cachedAtMs < :cutoffMs")
    suspend fun deleteExpiredCache(cutoffMs: Long)

    @Query(
        """
        DELETE FROM video_cache
        WHERE cacheKey NOT IN (
            SELECT cacheKey FROM video_cache ORDER BY cachedAtMs DESC LIMIT :maxRows
        )
        """
    )
    suspend fun pruneCacheToLimit(maxRows: Int)

    @Query("DELETE FROM video_cache")
    suspend fun clearAllCache()

    @Query("SELECT COUNT(*) FROM video_cache")
    fun observeCacheSize(): Flow<Int>

    @Query("SELECT * FROM video_cache ORDER BY cachedAtMs DESC")
    suspend fun getAllCachedVideos(): List<VideoCacheEntity>

    // --- Daily Watch Stats ---
    @Query("SELECT * FROM daily_watch_stats WHERE date = :date LIMIT 1")
    suspend fun getDailyStats(date: String): DailyWatchStatsEntity?

    @Query("SELECT * FROM daily_watch_stats WHERE date = :date LIMIT 1")
    fun observeDailyStats(date: String): Flow<DailyWatchStatsEntity?>

    @Query("SELECT * FROM daily_watch_stats ORDER BY date DESC LIMIT :limit")
    fun observeRecentDailyStats(limit: Int = 7): Flow<List<DailyWatchStatsEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDailyStatsIfAbsent(entity: DailyWatchStatsEntity)

    @Query(
        """
        UPDATE daily_watch_stats
        SET educationSeconds = educationSeconds + :deltaSeconds
        WHERE date = :date
        """
    )
    suspend fun incrementEducationSeconds(date: String, deltaSeconds: Long)

    @Query(
        """
        UPDATE daily_watch_stats
        SET entertainmentSeconds = entertainmentSeconds + :deltaSeconds
        WHERE date = :date
        """
    )
    suspend fun incrementEntertainmentSeconds(date: String, deltaSeconds: Long)

    @Query(
        """
        UPDATE daily_watch_stats
        SET blockedCount = blockedCount + 1
        WHERE date = :date
        """
    )
    suspend fun incrementBlockedCount(date: String)

    @Query(
        """
        UPDATE daily_watch_stats
        SET shortFormSeconds = shortFormSeconds + :deltaSeconds
        WHERE date = :date
        """
    )
    suspend fun incrementShortFormSeconds(date: String, deltaSeconds: Long)

    @Transaction
    suspend fun addShortFormSeconds(date: String, deltaSeconds: Long) {
        if (deltaSeconds <= 0L) return
        insertDailyStatsIfAbsent(DailyWatchStatsEntity(date = date))
        incrementShortFormSeconds(date, deltaSeconds)
    }

    @Transaction
    suspend fun addWatchSeconds(date: String, isEducation: Boolean, deltaSeconds: Long) {
        if (deltaSeconds <= 0L) return
        insertDailyStatsIfAbsent(DailyWatchStatsEntity(date = date))
        if (isEducation) {
            incrementEducationSeconds(date, deltaSeconds)
        } else {
            incrementEntertainmentSeconds(date, deltaSeconds)
        }
    }

    @Transaction
    suspend fun recordBlock(date: String) {
        insertDailyStatsIfAbsent(DailyWatchStatsEntity(date = date))
        incrementBlockedCount(date)
    }

    @Query("DELETE FROM daily_watch_stats WHERE date < :cutoffDate")
    suspend fun deleteOldDailyStats(cutoffDate: String)

    // --- Channel Whitelist / Blacklist ---
    @Query("SELECT * FROM channel_rules WHERE channelNormalized = :channelNormalized LIMIT 1")
    suspend fun getChannelRule(channelNormalized: String): ChannelRuleEntity?

    @Query("SELECT * FROM channel_rules ORDER BY createdAtMs DESC")
    fun observeChannelRules(): Flow<List<ChannelRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannelRule(rule: ChannelRuleEntity)

    @Query("DELETE FROM channel_rules WHERE channelNormalized = :channelNormalized")
    suspend fun deleteChannelRule(channelNormalized: String)

    // --- Watch Log ---
    @Query("SELECT * FROM watch_log ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 50): Flow<List<WatchLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWatchLog(log: WatchLogEntity)

    @Query(
        """
        DELETE FROM watch_log
        WHERE id NOT IN (
            SELECT id FROM watch_log ORDER BY timestampMs DESC LIMIT :maxRows
        )
        """
    )
    suspend fun pruneWatchLogToLimit(maxRows: Int)

    @Query("DELETE FROM watch_log")
    suspend fun clearWatchLog()
}
