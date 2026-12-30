package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.ChannelEntity
import kotlinx.coroutines.flow.Flow

data class CategoryChannelCount(
    val categoryId: Long,
    val channelCount: Int,
)

data class SourceChannelCount(
    val sourceId: Long,
    val channelCount: Int,
)

@Dao
interface ChannelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(channel: ChannelEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(channels: List<ChannelEntity>): List<Long>

    @Upsert
    suspend fun upsertAll(channels: List<ChannelEntity>): List<Long>

    @Query("SELECT * FROM channels WHERE isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels ORDER BY sortOrder ASC, name ASC")
    fun getAllIncludingHidden(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    fun getBySource(sourceId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    suspend fun getBySourceOnce(sourceId: Long): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id = :channelId LIMIT 1")
    suspend fun getById(channelId: Long): ChannelEntity?

    @Query(
        "SELECT * FROM channels WHERE categoryId = :categoryId AND isHidden = 0 " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun getByCategory(categoryId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE epgChannelId = :epgChannelId OR customEpgChannelId = :epgChannelId ORDER BY sortOrder ASC, name ASC")
    suspend fun getByEpgChannelId(epgChannelId: String): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE isHidden = 0 AND " +
            "(name LIKE '%' || :query || '%' OR customName LIKE '%' || :query || '%') " +
            "ORDER BY sortOrder ASC, name ASC",
    )
    fun searchByName(query: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isFavorite = 1 AND isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getFavorites(): Flow<List<ChannelEntity>>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0")
    fun countAll(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId")
    suspend fun countAllBySource(sourceId: Long): Int

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, isFavorite: Boolean)

    @Query("UPDATE channels SET isHidden = :isHidden WHERE id = :channelId")
    suspend fun setHidden(channelId: Long, isHidden: Boolean)

    @Query("UPDATE channels SET isHidden = :isHidden WHERE id IN (:channelIds)")
    suspend fun setHiddenByIds(channelIds: List<Long>, isHidden: Boolean)

    @Query(
        "UPDATE channels SET customName = :customName, customNumber = :customNumber, " +
            "customEpgChannelId = :customEpgChannelId, isHidden = :isHidden WHERE id = :channelId",
    )
    suspend fun updateEdits(
        channelId: Long,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        isHidden: Boolean,
    )

    @Query(
        "UPDATE channels SET isFavorite = :isFavorite, isHidden = :isHidden, " +
            "customName = :customName, customNumber = :customNumber, " +
            "customEpgChannelId = :customEpgChannelId, sortOrder = :sortOrder " +
            "WHERE id = :channelId",
    )
    suspend fun applyBackupOverride(
        channelId: Long,
        isFavorite: Boolean,
        isHidden: Boolean,
        customName: String?,
        customNumber: Int?,
        customEpgChannelId: String?,
        sortOrder: Int,
    )

    @Query("SELECT externalId FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteExternalIds(sourceId: Long): List<String>

    @Query("SELECT streamUrl FROM channels WHERE sourceId = :sourceId AND isFavorite = 1")
    suspend fun getFavoriteStreamUrls(sourceId: Long): List<String>

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)

    @Query("SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId AND isHidden = 0")
    suspend fun countBySource(sourceId: Long): Int

    @Query("SELECT * FROM channels WHERE isHidden = 1 ORDER BY name ASC")
    fun getHiddenChannels(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE isHidden = 1 ORDER BY name ASC")
    suspend fun getHiddenChannelsOnce(): List<ChannelEntity>

    @Query("UPDATE channels SET isHidden = 0 WHERE isHidden = 1")
    suspend fun restoreAllHidden()

    @Query("UPDATE channels SET epgChannelId = :epgChannelId WHERE id = :channelId")
    suspend fun updateAutoMatchedEpgChannelId(channelId: Long, epgChannelId: String?)

    @Query("UPDATE channels SET customEpgChannelId = :customEpgChannelId WHERE id = :channelId")
    suspend fun updateCustomEpgChannelId(channelId: Long, customEpgChannelId: String?)

    // --- SQL-scoped high-scale queries (Room schema v6 compatible; zero full-table loads) ---

    @Query(
        "SELECT COUNT(*) FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds))",
    )
    fun observeVisibleChannelCount(useSourceFilter: Int, sourceIds: List<Long>): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND c.isFavorite = 1 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds))",
    )
    fun observeFavoriteChannelCount(useSourceFilter: Int, sourceIds: List<Long>): Flow<Int>

    @Query(
        "SELECT c.categoryId AS categoryId, COUNT(*) AS channelCount FROM channels c " +
            "WHERE c.isHidden = 0 AND c.categoryId IS NOT NULL " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "GROUP BY c.categoryId",
    )
    fun observeCategoryChannelCounts(useSourceFilter: Int, sourceIds: List<Long>): Flow<List<CategoryChannelCount>>

    @Query("SELECT sourceId AS sourceId, COUNT(*) AS channelCount FROM channels GROUP BY sourceId")
    fun observeSourceChannelCounts(): Flow<List<SourceChannelCount>>

    @Query(
        "SELECT categoryId AS categoryId, COUNT(*) AS channelCount FROM channels " +
            "WHERE sourceId = :sourceId AND categoryId IS NOT NULL " +
            "GROUP BY categoryId",
    )
    suspend fun getCategoryCountsBySourceOnce(sourceId: Long): List<CategoryChannelCount>

    @Query(
        "SELECT categoryId AS categoryId, COUNT(*) AS channelCount FROM channels " +
            "WHERE sourceId = :sourceId AND categoryId IS NOT NULL " +
            "GROUP BY categoryId",
    )
    fun observeCategoryCountsBySource(sourceId: Long): Flow<List<CategoryChannelCount>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND c.categoryId = :categoryId AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeVisibleByCategory(
        categoryId: Long,
        useSourceFilter: Int,
        sourceIds: List<Long>,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND c.isFavorite = 1 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeVisibleFavorites(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeVisibleAllCapped(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "ORDER BY c.isFavorite DESC, c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeTopQuickJumpChannels(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "AND (:categoryId IS NULL OR c.categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR c.isFavorite = 1) " +
            "AND (:query = '' OR c.name LIKE '%' || :query || '%' " +
            "OR c.customName LIKE '%' || :query || '%' " +
            "OR CAST(c.channelNumber AS TEXT) LIKE '%' || :query || '%' " +
            "OR CAST(c.customNumber AS TEXT) LIKE '%' || :query || '%') " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun searchVisibleChannels(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        categoryId: Long?,
        favoritesOnly: Int,
        query: String,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "WHERE c.isHidden = 0 " +
            "AND c.id != :excludeChannelId " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "AND (:query = '' OR c.name LIKE '%' || :query || '%' " +
            "OR c.customName LIKE '%' || :query || '%') " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    suspend fun searchBackupChannelsAcrossAllCategories(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        excludeChannelId: Long,
        query: String,
        limit: Int,
    ): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE id IN (:channelIds) AND isHidden = 0")
    suspend fun getByIds(channelIds: List<Long>): List<ChannelEntity>

    @Query(
        "SELECT * FROM channels WHERE sourceId = :sourceId " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "AND (:query = '' OR name LIKE '%' || :query || '%' " +
            "OR customName LIKE '%' || :query || '%' " +
            "OR epgChannelId LIKE '%' || :query || '%' " +
            "OR customEpgChannelId LIKE '%' || :query || '%') " +
            "ORDER BY sortOrder ASC, name ASC LIMIT :limit OFFSET :offset",
    )
    suspend fun getBySourceFilteredPage(
        sourceId: Long,
        categoryId: Long?,
        query: String,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity>

    @Query(
        "SELECT COUNT(*) FROM channels WHERE sourceId = :sourceId " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "AND (:query = '' OR name LIKE '%' || :query || '%' " +
            "OR customName LIKE '%' || :query || '%' " +
            "OR epgChannelId LIKE '%' || :query || '%' " +
            "OR customEpgChannelId LIKE '%' || :query || '%')",
    )
    suspend fun countBySourceFiltered(
        sourceId: Long,
        categoryId: Long?,
        query: String,
    ): Int

    @Query(
        "SELECT * FROM channels WHERE sourceId = :sourceId " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "ORDER BY sortOrder ASC, name ASC LIMIT :limit",
    )
    fun observeBySourceFilteredCapped(
        sourceId: Long,
        categoryId: Long?,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT DISTINCT UPPER(SUBSTR(TRIM(COALESCE(NULLIF(TRIM(c.customName), ''), c.name)), 1, 1)) " +
            "FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "AND (:categoryId IS NULL OR c.categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR c.isFavorite = 1)",
    )
    fun observeVisibleFirstChars(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        categoryId: Long?,
        favoritesOnly: Int,
    ): Flow<List<String>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "AND (:categoryId IS NULL OR c.categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR c.isFavorite = 1) " +
            "AND UPPER(TRIM(COALESCE(NULLIF(TRIM(c.customName), ''), c.name))) LIKE :prefix || '%' " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeVisibleByAlphaPrefix(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        categoryId: Long?,
        favoritesOnly: Int,
        prefix: String,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT c.* FROM channels c " +
            "LEFT JOIN categories cat ON c.categoryId = cat.id " +
            "WHERE c.isHidden = 0 AND (cat.id IS NULL OR cat.isHidden = 0) " +
            "AND (:useSourceFilter = 0 OR c.sourceId IN (:sourceIds)) " +
            "AND (:categoryId IS NULL OR c.categoryId = :categoryId) " +
            "AND (:favoritesOnly = 0 OR c.isFavorite = 1) " +
            "AND NOT (UPPER(SUBSTR(TRIM(COALESCE(NULLIF(TRIM(c.customName), ''), c.name)), 1, 1)) BETWEEN 'A' AND 'Z') " +
            "ORDER BY c.sortOrder ASC, c.name ASC LIMIT :limit",
    )
    fun observeVisibleByNonAlphaPrefix(
        useSourceFilter: Int,
        sourceIds: List<Long>,
        categoryId: Long?,
        favoritesOnly: Int,
        limit: Int,
    ): Flow<List<ChannelEntity>>

    @Query(
        "SELECT * FROM channels " +
            "WHERE categoryId = :categoryId AND isHidden = 0 " +
            "ORDER BY COALESCE(customNumber, channelNumber, 2147483647) ASC, sortOrder ASC, name ASC " +
            "LIMIT :limit",
    )
    suspend fun getPreviewChannelsForCategory(
        categoryId: Long,
        limit: Int = 50,
    ): List<ChannelEntity>

    @Query(
        "SELECT COUNT(*) FROM channels " +
            "WHERE categoryId = :categoryId AND isHidden = 0",
    )
    suspend fun countPreviewChannelsForCategory(categoryId: Long): Int
}
