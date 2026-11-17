package com.qingning.impression.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * [longPressVoice] switches the long-press entry between voice-to-text and the text keyboard.
 * [voiceAsBubble] only changes how a voice trace is presented, never what is stored.
 */
enum class PanelMaterialStyle { REGULAR, THIN, THICK, THICKEST }

internal const val MIN_MARK_FONT_SIZE = 16
internal const val MAX_MARK_FONT_SIZE = 32
internal const val DEFAULT_MARK_FONT_SIZE = 24

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("impression", Context.MODE_PRIVATE)

    var longPressVoice by mutableStateOf(prefs.getBoolean(KEY_LONG_PRESS_VOICE, true))
        private set

    var voiceAsBubble by mutableStateOf(prefs.getBoolean(KEY_VOICE_BUBBLE, true))
        private set

    var markFontSize by mutableStateOf(
        prefs.getInt(KEY_MARK_FONT_SIZE, DEFAULT_MARK_FONT_SIZE)
            .coerceIn(MIN_MARK_FONT_SIZE, MAX_MARK_FONT_SIZE),
    )
        private set

    var panelMaterial by mutableStateOf(
        runCatching {
            PanelMaterialStyle.valueOf(
                prefs.getString(KEY_PANEL_MATERIAL, PanelMaterialStyle.REGULAR.name)
                    ?: PanelMaterialStyle.REGULAR.name,
            )
        }.getOrDefault(PanelMaterialStyle.REGULAR),
    )
        private set

    fun updateLongPressVoice(enabled: Boolean) {
        longPressVoice = enabled
        prefs.edit().putBoolean(KEY_LONG_PRESS_VOICE, enabled).apply()
    }

    fun updateVoiceAsBubble(enabled: Boolean) {
        voiceAsBubble = enabled
        prefs.edit().putBoolean(KEY_VOICE_BUBBLE, enabled).apply()
    }

    fun updateMarkFontSize(size: Int) {
        val bounded = size.coerceIn(MIN_MARK_FONT_SIZE, MAX_MARK_FONT_SIZE)
        if (markFontSize == bounded) return
        markFontSize = bounded
        prefs.edit().putInt(KEY_MARK_FONT_SIZE, bounded).apply()
    }

    fun updatePanelMaterial(style: PanelMaterialStyle) {
        panelMaterial = style
        prefs.edit().putString(KEY_PANEL_MATERIAL, style.name).apply()
    }

    private companion object {
        const val KEY_LONG_PRESS_VOICE = "long_press_voice"
        const val KEY_VOICE_BUBBLE = "voice_bubble"
        const val KEY_MARK_FONT_SIZE = "mark_font_size"
        const val KEY_PANEL_MATERIAL = "panel_material"
    }
}
