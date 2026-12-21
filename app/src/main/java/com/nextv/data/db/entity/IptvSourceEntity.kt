package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * User-configured IPTV provider entry (Xtream Codes server or M3U/XMLTV playlist).
 */
@Entity(
    tableName = "iptv_sources",
    indices = [
        Index(value = ["profileId"]),
    ],
)
data class IptvSourceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val profileId: String? = null,
    val name: String,
    val type: String,
    val serverUrl: String,
    val epgUrl: String? = null,
    val credentialKey: String? = null,
    val isEnabled: Boolean = true,
    val epgOffsetMinutes: Int = 0,
    val lastSyncedEpoch: Long? = null,
    val status: String = "IDLE",
    val createdAtEpoch: Long,
)
