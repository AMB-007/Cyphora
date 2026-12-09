package com.shieldguard.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_history")
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val type: String,
    val durationMs: Long,
    val appsScanned: Int,
    val threatsFound: Int,
    val junkBytesFound: Long,
    val junkBytesCleaned: Long,
    val score: Int,
)
