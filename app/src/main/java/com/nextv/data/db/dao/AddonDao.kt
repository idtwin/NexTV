package com.nextv.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.nextv.data.db.entity.AddonEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AddonDao {
    @Upsert
    suspend fun upsert(addon: AddonEntity)

    @Query("SELECT * FROM addons ORDER BY priority ASC, installedAtEpoch ASC")
    fun getAll(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM addons WHERE isEnabled = 1 ORDER BY priority ASC, installedAtEpoch ASC")
    fun getEnabled(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM addons ORDER BY priority ASC, installedAtEpoch ASC")
    suspend fun getAllOnce(): List<AddonEntity>

    @Query("SELECT * FROM addons WHERE isEnabled = 1 ORDER BY priority ASC, installedAtEpoch ASC")
    suspend fun getEnabledOnce(): List<AddonEntity>

    @Query("SELECT * FROM addons WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AddonEntity?

    @Query("UPDATE addons SET priority = :priority WHERE id = :id")
    suspend fun updatePriority(id: String, priority: Int)

    @Query(
        "UPDATE addons SET name = :name, version = :version, description = :description, " +
            "resourcesJson = :resourcesJson, catalogsJson = :catalogsJson WHERE id = :id",
    )
    suspend fun updateManifestMetadata(
        id: String,
        name: String,
        version: String,
        description: String?,
        resourcesJson: String?,
        catalogsJson: String? = null,
    )

    @Query("UPDATE addons SET isEnabled = :isEnabled WHERE id = :id")
    suspend fun setEnabled(id: String, isEnabled: Boolean)

    @Query("DELETE FROM addons WHERE id = :id")
    suspend fun deleteById(id: String)
}
