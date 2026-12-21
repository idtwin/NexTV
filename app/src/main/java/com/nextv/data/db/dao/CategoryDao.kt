package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(category: CategoryEntity): Long

    @Upsert
    suspend fun upsertAll(categories: List<CategoryEntity>): List<Long>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    fun getAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE isHidden = 0 ORDER BY sortOrder ASC, name ASC")
    fun getVisible(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    fun getBySource(sourceId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE sourceId = :sourceId ORDER BY sortOrder ASC, name ASC")
    suspend fun getBySourceOnce(sourceId: Long): List<CategoryEntity>

    @Query("UPDATE categories SET isHidden = :isHidden WHERE id = :categoryId")
    suspend fun setHidden(categoryId: Long, isHidden: Boolean)

    @Query("UPDATE categories SET isHidden = :isHidden WHERE id IN (:categoryIds)")
    suspend fun setHiddenByIds(categoryIds: List<Long>, isHidden: Boolean)

    @Query("UPDATE categories SET isHidden = :isHidden WHERE sourceId = :sourceId")
    suspend fun setAllHiddenForSource(sourceId: Long, isHidden: Boolean)

    @Query("DELETE FROM categories WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)
}
