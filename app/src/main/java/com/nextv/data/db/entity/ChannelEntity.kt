package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Live IPTV channel entry linked to an [IptvSourceEntity] and optional [CategoryEntity].
 */
@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = IptvSourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["categoryId"]),
        Index(value = ["epgChannelId"]),
        Index(value = ["name"]),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sourceId: Long,
    val categoryId: Long? = null,
    val externalId: String,
    val epgChannelId: String? = null,
    val name: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val channelNumber: Int? = null,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val customName: String? = null,
    val customNumber: Int? = null,
    val customEpgChannelId: String? = null,
    val sortOrder: Int = 0,
) {
    val effectiveName: String
        get() = customName?.trim()?.takeIf { it.isNotEmpty() } ?: name

    val effectiveChannelNumber: Int?
        get() = customNumber ?: channelNumber

    val effectiveEpgChannelId: String?
        get() = customEpgChannelId?.trim()?.takeIf { it.isNotEmpty() }
            ?: epgChannelId?.trim()?.takeIf { it.isNotEmpty() }
}
