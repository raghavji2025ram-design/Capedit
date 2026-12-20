package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val videoPath: String,
    val durationMs: Long,
    val language: String,
    val globalStyleJson: String,
    val positionPreset: String,
    val boxOffsetX: Float,
    val boxOffsetY: Float,
    val segmentsJson: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "custom_swatches")
data class CustomSwatchEntity(
    @PrimaryKey val id: String,
    val colorHex: String,
    val createdAt: Long
)

@Entity(tableName = "custom_fonts")
data class CustomFontEntity(
    @PrimaryKey val id: String,
    val familyName: String,
    val filePath: String,
    val createdAt: Long
)
