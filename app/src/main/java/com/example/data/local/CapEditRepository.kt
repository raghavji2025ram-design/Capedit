package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.data.model.BackupFont
import com.example.data.model.CapEditBackup
import com.example.data.model.CaptionJson
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.CustomSwatch
import com.example.data.model.HighlightPreset
import com.example.data.model.Project
import com.example.data.model.Style
import com.example.data.model.collectUsedColors
import com.example.media.FontManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class BackupExportInfo(
    val file: File,
    val uri: Uri,
    val colorCount: Int,
    val fontCount: Int,
    val customFontEmbeddedCount: Int,
    val presetCount: Int,
    val savedLocation: String
)

data class BackupRestoreSummary(
    val colorsAdded: Int,
    val fontsAdded: Int,
    val presetsAdded: Int
)

private const val MAX_BACKUP_FONT_BYTES = 5 * 1024 * 1024 // 5 MB safety cap per embedded font

class CapEditRepository(
    private val context: Context,
    private val dao: CapEditDao
) {
    private val presetsFile = File(context.filesDir, "highlight_presets.json")
    private val _highlightPresets = MutableStateFlow<List<HighlightPreset>>(emptyList())
    val highlightPresets: StateFlow<List<HighlightPreset>> = _highlightPresets.asStateFlow()

    val projects: Flow<List<Project>> = dao.observeProjects().map { list ->
        list.map { it.toDomain() }
    }

    val swatches: Flow<List<CustomSwatch>> = dao.observeSwatches().map { list ->
        list.map { CustomSwatch(id = it.id, colorHex = it.colorHex, createdAt = it.createdAt) }
    }

    val fonts: Flow<List<CustomFont>> = dao.observeCustomFonts().map { list ->
        val custom = list.map {
            CustomFont(
                id = it.id,
                familyName = it.familyName,
                filePath = it.filePath,
                isBundled = false
            )
        }
        FontManager.bundledFonts + custom
    }

    suspend fun loadHighlightPresets() = withContext(Dispatchers.IO) {
        val loaded = runCatching {
            if (presetsFile.exists()) {
                CaptionJson.decodePresets(presetsFile.readText(Charsets.UTF_8))
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        _highlightPresets.value = loaded
    }

    private suspend fun persistPresets(list: List<HighlightPreset>) = withContext(Dispatchers.IO) {
        _highlightPresets.value = list
        runCatching {
            presetsFile.writeText(CaptionJson.encodePresets(list), Charsets.UTF_8)
        }
    }

    suspend fun saveHighlightPreset(name: String, style: Style): HighlightPreset {
        val cleanName = name.trim().ifEmpty { "Preset ${_highlightPresets.value.size + 1}" }
        // Strip segment-level rotation/lock so applying a highlight preset keeps caption orientation clean
        val sanitizedStyle = style.copy(
            rotationDeg = 0f,
            rotationLocked = false
        )
        val preset = HighlightPreset(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            style = sanitizedStyle,
            createdAt = System.currentTimeMillis()
        )
        val updated = listOf(preset) + _highlightPresets.value
        persistPresets(updated)
        return preset
    }

    suspend fun deleteHighlightPreset(id: String) {
        val updated = _highlightPresets.value.filterNot { it.id == id }
        persistPresets(updated)
    }

    suspend fun seedDefaultSwatchesIfEmpty(current: List<CustomSwatch>) {
        if (current.isNotEmpty()) return
        val defaults = listOf(
            "#FFFFFFFF", "#FFF5D547", "#FFFF5A5F", "#FF34D399",
            "#FF38BDF8", "#FFFB923C", "#FF000000"
        )
        defaults.forEachIndexed { idx, hex ->
            dao.insertSwatch(
                CustomSwatchEntity(
                    id = "default_$idx",
                    colorHex = hex,
                    createdAt = idx.toLong()
                )
            )
        }
    }

    suspend fun saveProject(project: Project) {
        dao.upsertProject(project.copy(updatedAt = System.currentTimeMillis()).toEntity())
    }

    suspend fun getProject(id: String): Project? = dao.getProjectById(id)?.toDomain()

    suspend fun deleteProject(project: Project) = withContext(Dispatchers.IO) {
        dao.deleteProjectById(project.id)
        runCatching {
            val file = File(project.videoPath)
            if (file.exists() && file.absolutePath.startsWith(context.filesDir.absolutePath)) {
                file.delete()
            }
        }
    }

    suspend fun addSwatch(colorHex: String) {
        dao.insertSwatch(
            CustomSwatchEntity(
                id = UUID.randomUUID().toString(),
                colorHex = colorHex.uppercase(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteSwatch(id: String) {
        dao.deleteSwatchById(id)
    }

    suspend fun importCustomFont(uri: Uri, displayName: String): Result<CustomFont> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = displayName
                    .substringBeforeLast(".")
                    .replace(Regex("[^a-zA-Z0-9 _-]"), " ")
                    .trim()
                    .ifEmpty { "Custom Font ${System.currentTimeMillis() % 1000}" }
                val ext = if (displayName.lowercase().endsWith(".otf")) "otf" else "ttf"
                val fontsDir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
                val id = UUID.randomUUID().toString()
                val destFile = File(fontsDir, "$id.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Unable to read selected font file.")

                // Validate typeface parses cleanly before saving
                val valid = FontManager.registerUploadedFont(cleanName, destFile)
                if (!valid) {
                    destFile.delete()
                    error("Unsupported or corrupted font file. Choose a valid .ttf or .otf file.")
                }

                val entity = CustomFontEntity(
                    id = id,
                    familyName = cleanName,
                    filePath = destFile.absolutePath,
                    createdAt = System.currentTimeMillis()
                )
                dao.insertCustomFont(entity)
                CustomFont(
                    id = id,
                    familyName = cleanName,
                    filePath = destFile.absolutePath,
                    isBundled = false
                )
            }
        }

    suspend fun deleteCustomFont(font: CustomFont) = withContext(Dispatchers.IO) {
        if (font.isBundled) return@withContext
        dao.deleteCustomFontById(font.id)
        FontManager.unregisterFont(font.familyName)
        font.filePath?.let { path ->
            runCatching { File(path).delete() }
        }
    }

    suspend fun exportBackup(
        allProjects: List<Project>,
        allSwatches: List<CustomSwatch>,
        allFonts: List<CustomFont>,
        allPresets: List<HighlightPreset>
    ): Result<BackupExportInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val usedColors = collectUsedColors(allProjects, allSwatches, allPresets)
            var embeddedCustomCount = 0
            val backupFonts = allFonts.map { font ->
                if (font.isBundled || font.filePath.isNullOrBlank()) {
                    BackupFont(familyName = font.familyName, isBundled = true)
                } else {
                    val file = File(font.filePath)
                    val ext = file.extension.lowercase(Locale.US).takeIf { it == "otf" || it == "ttf" } ?: "ttf"
                    val b64 = if (file.exists() && file.length() in 1..MAX_BACKUP_FONT_BYTES) {
                        embeddedCustomCount++
                        Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                    } else null
                    BackupFont(
                        familyName = font.familyName,
                        isBundled = false,
                        ext = ext,
                        base64Data = b64
                    )
                }
            }

            val backup = CapEditBackup(
                version = 1,
                createdAt = System.currentTimeMillis(),
                colors = usedColors,
                fonts = backupFonts,
                presets = allPresets
            )
            val json = CaptionJson.encodeBackup(backup)

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "capedit_backup_$stamp.json"
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportDir, fileName)
            outFile.writeText(json, Charsets.UTF_8)

            var savedLocation = "App cache (ready to share)"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/json")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CapEdit")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val dlUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    if (dlUri != null) {
                        resolver.openOutputStream(dlUri)?.use { os ->
                            os.write(json.toByteArray(Charsets.UTF_8))
                        }
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(dlUri, values, null, null)
                        savedLocation = "Downloads/CapEdit/$fileName"
                    }
                }
            }

            val shareUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            BackupExportInfo(
                file = outFile,
                uri = shareUri,
                colorCount = usedColors.size,
                fontCount = backupFonts.size,
                customFontEmbeddedCount = embeddedCustomCount,
                presetCount = allPresets.size,
                savedLocation = savedLocation
            )
        }
    }

    suspend fun importBackup(uri: Uri): Result<BackupRestoreSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: error("Could not read backup file.")
            val backup = CaptionJson.decodeBackup(raw)
                ?: error("Invalid CapEdit backup JSON file.")

            // 1. Restore colors (deduped)
            val existingSwatches = dao.observeSwatches().first()
                .map { it.colorHex.uppercase(Locale.US) }
                .toMutableSet()
            var colorsAdded = 0
            backup.colors.forEach { rawHex ->
                val clean = rawHex.trim().uppercase(Locale.US)
                if (clean.matches(Regex("^#([0-9A-F]{6}|[0-9A-F]{8})$")) && existingSwatches.add(clean)) {
                    dao.insertSwatch(
                        CustomSwatchEntity(
                            id = UUID.randomUUID().toString(),
                            colorHex = clean,
                            createdAt = System.currentTimeMillis()
                        )
                    )
                    colorsAdded++
                }
            }

            // 2. Restore custom fonts from Base64
            val existingFonts = dao.observeCustomFonts().first()
                .map { it.familyName.lowercase(Locale.US) }
                .toMutableSet()
            val bundledNames = FontManager.bundledFonts.map { it.familyName.lowercase(Locale.US) }.toSet()
            val fontsDir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
            var fontsAdded = 0
            backup.fonts.forEach { bf ->
                if (!bf.isBundled && !bf.base64Data.isNullOrBlank()) {
                    val key = bf.familyName.trim().lowercase(Locale.US)
                    if (key.isNotEmpty() && key !in bundledNames && key !in existingFonts) {
                        runCatching {
                            val bytes = Base64.decode(bf.base64Data, Base64.DEFAULT)
                            val ext = if (bf.ext.equals("otf", ignoreCase = true)) "otf" else "ttf"
                            val id = UUID.randomUUID().toString()
                            val dest = File(fontsDir, "$id.$ext")
                            dest.writeBytes(bytes)
                            if (FontManager.registerUploadedFont(bf.familyName.trim(), dest)) {
                                dao.insertCustomFont(
                                    CustomFontEntity(
                                        id = id,
                                        familyName = bf.familyName.trim(),
                                        filePath = dest.absolutePath,
                                        createdAt = System.currentTimeMillis()
                                    )
                                )
                                existingFonts.add(key)
                                fontsAdded++
                            } else {
                                dest.delete()
                            }
                        }
                    }
                }
            }

            // 3. Restore Highlight Presets (deduped by id or same name)
            val currentPresets = _highlightPresets.value.toMutableList()
            val existingPresetIds = currentPresets.map { it.id }.toMutableSet()
            val existingPresetNames = currentPresets.map { it.name.trim().lowercase(Locale.US) }.toMutableSet()
            var presetsAdded = 0
            backup.presets.forEach { preset ->
                val nameKey = preset.name.trim().lowercase(Locale.US)
                if (preset.id !in existingPresetIds && nameKey !in existingPresetNames) {
                    val safePreset = preset.copy(
                        style = preset.style.copy(rotationDeg = 0f, rotationLocked = false)
                    )
                    currentPresets.add(0, safePreset)
                    existingPresetIds.add(safePreset.id)
                    existingPresetNames.add(nameKey)
                    presetsAdded++
                }
            }
            if (presetsAdded > 0) {
                persistPresets(currentPresets)
            }

            BackupRestoreSummary(
                colorsAdded = colorsAdded,
                fontsAdded = fontsAdded,
                presetsAdded = presetsAdded
            )
        }
    }

    fun openBackupShareSheet(uri: Uri) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "CapEdit Colors, Fonts & Presets Backup")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share CapEdit Backup").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun ProjectEntity.toDomain(): Project = Project(
        id = id,
        title = title,
        videoPath = videoPath,
        durationMs = durationMs,
        language = runCatching { CaptionLanguage.valueOf(language) }.getOrDefault(CaptionLanguage.HINGLISH),
        globalStyle = CaptionJson.decodeStyle(globalStyleJson),
        positionPreset = runCatching { CaptionPosition.valueOf(positionPreset) }.getOrDefault(CaptionPosition.BOTTOM),
        boxOffsetX = boxOffsetX,
        boxOffsetY = boxOffsetY,
        segments = CaptionJson.decodeSegments(segmentsJson),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun Project.toEntity(): ProjectEntity = ProjectEntity(
        id = id,
        title = title,
        videoPath = videoPath,
        durationMs = durationMs,
        language = language.name,
        globalStyleJson = CaptionJson.encodeStyle(globalStyle),
        positionPreset = positionPreset.name,
        boxOffsetX = boxOffsetX,
        boxOffsetY = boxOffsetY,
        segmentsJson = CaptionJson.encodeSegments(segments),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

