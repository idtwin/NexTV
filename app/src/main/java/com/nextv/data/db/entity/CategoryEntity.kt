package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Group or bouquet category belonging to a configured IPTV source.
 */
@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = IptvSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sourceId", "externalId", "type"], unique = true),
    ],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sourceId: Long,
    val externalId: String,
    val name: String,
    val type: String,
    val sortOrder: Int = 0,
    val isHidden: Boolean = false,
)
