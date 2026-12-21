package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Installed bring-your-own Stremio-protocol add-on descriptor.
 */
@Entity(
    tableName = "addons",
    indices = [
        Index(value = ["isEnabled", "priority"]),
    ],
)
data class AddonEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val manifestUrl: String,
    val version: String,
    val description: String? = null,
    val resourcesJson: String? = null,
    val catalogsJson: String? = null,
    val isEnabled: Boolean = true,
    val priority: Int = 0,
    val installedAtEpoch: Long,
)
