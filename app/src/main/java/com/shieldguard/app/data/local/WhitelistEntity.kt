package com.shieldguard.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "whitelist")
data class WhitelistEntity(
    @PrimaryKey
    val packageName: String,
    val label: String,
    val addedAt: Long,
)
