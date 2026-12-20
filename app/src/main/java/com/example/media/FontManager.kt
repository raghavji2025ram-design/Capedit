package com.example.media

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.model.CustomFont
import com.example.ui.theme.HindFontFamily
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MontserratFontFamily
import com.example.ui.theme.NotoSansDevanagariFontFamily
import com.example.ui.theme.PoppinsFontFamily
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object FontManager {
    val bundledFonts: List<CustomFont> = listOf(
        CustomFont(id = "bundled_poppins", familyName = "Poppins", filePath = null, isBundled = true),
        CustomFont(id = "bundled_montserrat", familyName = "Montserrat", filePath = null, isBundled = true),
        CustomFont(id = "bundled_noto_dev", familyName = "Noto Sans Devanagari", filePath = null, isBundled = true),
        CustomFont(id = "bundled_hind", familyName = "Hind", filePath = null, isBundled = true),
        CustomFont(id = "bundled_inter", familyName = "Inter", filePath = null, isBundled = true),
        CustomFont(id = "bundled_mono", familyName = "JetBrains Mono", filePath = null, isBundled = true)
    )

    private val customTypefaces = ConcurrentHashMap<String, Typeface>()
    private val customComposeFamilies = ConcurrentHashMap<String, FontFamily>()

    fun preloadCustomFonts(fonts: List<CustomFont>) {
        fonts.filter { !it.isBundled && !it.filePath.isNullOrBlank() }.forEach { font ->
            val file = File(font.filePath!!)
            if (file.exists() && !customTypefaces.containsKey(font.familyName)) {
                registerUploadedFont(font.familyName, file)
            }
        }
    }

    fun registerUploadedFont(familyName: String, file: File): Boolean {
        return try {
            val tf = Typeface.createFromFile(file) ?: return false
            customTypefaces[familyName] = tf
            customComposeFamilies[familyName] = FontFamily(
                androidx.compose.ui.text.font.Typeface(tf)
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun unregisterFont(familyName: String) {
        customTypefaces.remove(familyName)
        customComposeFamilies.remove(familyName)
    }

    fun getComposeFontFamily(familyName: String): FontFamily {
        customComposeFamilies[familyName]?.let { return it }
        return when (familyName) {
            "Poppins" -> PoppinsFontFamily
            "Montserrat" -> MontserratFontFamily
            "Noto Sans Devanagari" -> NotoSansDevanagariFontFamily
            "Hind" -> HindFontFamily
            "Inter" -> InterFontFamily
            "JetBrains Mono" -> JetBrainsMonoFontFamily
            else -> PoppinsFontFamily
        }
    }

    fun getAndroidTypeface(
        context: Context,
        familyName: String,
        bold: Boolean,
        italic: Boolean
    ): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val base = customTypefaces[familyName] ?: runCatching {
            val resId = when (familyName) {
                "Poppins" -> R.font.poppins
                "Montserrat" -> R.font.montserrat
                "Noto Sans Devanagari" -> R.font.noto_sans_devanagari
                "Hind" -> R.font.hind
                "Inter" -> R.font.inter
                "JetBrains Mono" -> R.font.jetbrains_mono
                else -> R.font.poppins
            }
            ResourcesCompat.getFont(context, resId)
        }.getOrNull() ?: Typeface.DEFAULT

        return Typeface.create(base, style)
    }

    fun composeFontWeight(bold: Boolean): FontWeight =
        if (bold) FontWeight.Bold else FontWeight.Normal
}
