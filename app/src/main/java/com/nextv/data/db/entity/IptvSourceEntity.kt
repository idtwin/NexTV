package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * User-configured IPTV provider entry (Xtream Codes server or M3U/XMLTV playlist).
 */
@Entity(tableName = "iptv_sources")
data class IptvSourceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: String,
    val serverUrl: String,
    val epgUrl: String? = null,
    val credentialKey: String? = null,
    val isEnabled: Boolean = true,
    val lastSyncedEpoch: Long? = null,
    val status: String = "IDLE",
    val createdAtEpoch: Long,
)
