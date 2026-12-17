package com.nextv.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * XMLTV electronic program guide entry indexed for fast channel/time-window overlap queries.
 */
@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["epgChannelId", "startEpoch", "endEpoch"]),
    ],
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val epgChannelId: String,
    val title: String,
    val description: String? = null,
    val category: String? = null,
    val startEpoch: Long,
    val endEpoch: Long,
    val iconUrl: String? = null,
)
