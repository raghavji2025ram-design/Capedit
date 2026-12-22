package com.example.data.model

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object CaptionJson {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val styleAdapter = moshi.adapter(Style::class.java)
    private val segmentListType = Types.newParameterizedType(List::class.java, Segment::class.java)
    private val segmentListAdapter = moshi.adapter<List<Segment>>(segmentListType)
    private val presetListType = Types.newParameterizedType(List::class.java, HighlightPreset::class.java)
    private val presetListAdapter = moshi.adapter<List<HighlightPreset>>(presetListType)
    private val backupAdapter = moshi.adapter(CapEditBackup::class.java)

    fun encodeStyle(style: Style): String = styleAdapter.toJson(style)

    fun decodeStyle(json: String): Style =
        runCatching { styleAdapter.fromJson(json) }.getOrNull() ?: Style()

    fun encodeSegments(segments: List<Segment>): String = segmentListAdapter.toJson(segments)

    fun decodeSegments(json: String): List<Segment> =
        runCatching { segmentListAdapter.fromJson(json) }.getOrNull().orEmpty()

    fun encodePresets(presets: List<HighlightPreset>): String = presetListAdapter.toJson(presets)

    fun decodePresets(json: String): List<HighlightPreset> =
        runCatching { presetListAdapter.fromJson(json) }.getOrNull().orEmpty()

    fun encodeBackup(backup: CapEditBackup): String = backupAdapter.toJson(backup)

    fun decodeBackup(json: String): CapEditBackup? =
        runCatching { backupAdapter.fromJson(json) }.getOrNull()
}

