package com.focusguard.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AppLimitDao {
    @Query("SELECT * FROM app_limits ORDER BY appLabel ASC")
    fun observeAll(): Flow<List<AppLimitEntity>>

    @Query("SELECT * FROM app_limits WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<AppLimitEntity>

    @Query("SELECT * FROM app_limits WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): AppLimitEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppLimitEntity): Long

    @Update
    suspend fun update(entity: AppLimitEntity)

    @Delete
    suspend fun delete(entity: AppLimitEntity)

    @Query("UPDATE app_limits SET usedMillisToday = :usedMillis, lastResetDayKey = :dayKey WHERE packageName = :packageName")
    suspend fun updateUsage(packageName: String, usedMillis: Long, dayKey: String)

    @Query("UPDATE app_limits SET usedMillisToday = 0, lastResetDayKey = :dayKey")
    suspend fun resetAllUsage(dayKey: String)
}

@Dao
interface BlockedKeywordDao {
    @Query("SELECT * FROM blocked_keywords ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BlockedKeywordEntity>>

    @Query("SELECT * FROM blocked_keywords WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<BlockedKeywordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: BlockedKeywordEntity): Long

    @Update
    suspend fun update(entity: BlockedKeywordEntity)

    @Delete
    suspend fun delete(entity: BlockedKeywordEntity)
}

@Dao
interface DnsPatternDao {
    @Query("SELECT * FROM dns_patterns ORDER BY isDefault DESC, pattern ASC")
    fun observeAll(): Flow<List<DnsPatternEntity>>

    @Query("SELECT * FROM dns_patterns WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<DnsPatternEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: DnsPatternEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<DnsPatternEntity>)

    @Update
    suspend fun update(entity: DnsPatternEntity)

    @Delete
    suspend fun delete(entity: DnsPatternEntity)
}

@Dao
interface MonitoredPackageDao {
    @Query("SELECT * FROM monitored_packages ORDER BY category ASC, packageName ASC")
    fun observeAll(): Flow<List<MonitoredPackageEntity>>

    @Query("SELECT * FROM monitored_packages WHERE category = :category AND enabled = 1")
    suspend fun getEnabledByCategory(category: String): List<MonitoredPackageEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: MonitoredPackageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<MonitoredPackageEntity>)

    @Update
    suspend fun update(entity: MonitoredPackageEntity)

    @Delete
    suspend fun delete(entity: MonitoredPackageEntity)
}

@Dao
interface EventLogDao {
    @Query("SELECT * FROM event_logs ORDER BY timestamp DESC LIMIT 200")
    fun observeRecent(): Flow<List<EventLogEntity>>

    @Insert
    suspend fun insert(entity: EventLogEntity)

    @Query("DELETE FROM event_logs")
    suspend fun clearAll()

    @Query("DELETE FROM event_logs WHERE id NOT IN (SELECT id FROM event_logs ORDER BY timestamp DESC LIMIT :keepCount)")
    suspend fun trimOldLogs(keepCount: Int = 300)
}
