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

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("impression", Context.MODE_PRIVATE)

    var longPressVoice by mutableStateOf(prefs.getBoolean(KEY_LONG_PRESS_VOICE, true))
        private set

    var voiceAsBubble by mutableStateOf(prefs.getBoolean(KEY_VOICE_BUBBLE, true))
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

    fun updatePanelMaterial(style: PanelMaterialStyle) {
        panelMaterial = style
        prefs.edit().putString(KEY_PANEL_MATERIAL, style.name).apply()
    }

    private companion object {
        const val KEY_LONG_PRESS_VOICE = "long_press_voice"
        const val KEY_VOICE_BUBBLE = "voice_bubble"
        const val KEY_PANEL_MATERIAL = "panel_material"
    }
}
