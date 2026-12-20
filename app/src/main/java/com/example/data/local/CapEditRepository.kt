package com.example.data.local

import android.content.Context
import android.net.Uri
import com.example.data.model.CaptionJson
import com.example.data.model.CaptionLanguage
import com.example.data.model.CaptionPosition
import com.example.data.model.CustomFont
import com.example.data.model.CustomSwatch
import com.example.data.model.Project
import com.example.media.FontManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class CapEditRepository(
    private val context: Context,
    private val dao: CapEditDao
) {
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
