package com.qingning.impression.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * [longPressVoice] switches the long-press entry between voice-to-text and the text keyboard.
 * [markCharsPerLine] fixes how many characters a mark line shows: the panel width follows the
 * font size instead of being hard-coded, so the height stays predictable.
 */
enum class PanelMaterialStyle { REGULAR, THIN, THICK, THICKEST }

/**
 * Selectable 3D spatial chimes played from a mark's Entity when locating it from Recent.
 * Ordered by directional clarity after [NONE]; all audio assets are mono 16-bit PCM WAVs for
 * optimal ObjectAudioComponent HRTF playback.
 */
enum class LocateSound(
    val assetFileName: String?,
    val durationMillis: Long,
) {
    NONE(null, 0L),
    WARM("locate_warm.wav", 1550L),
    ECHO("locate_echo.wav", 2250L),
    BELL("locate_bell.wav", 1800L),
    RISE("locate_rise.wav", 1200L),
    CLASSIC("locate_classic.wav", 600L),
}

internal val DEFAULT_LOCATE_SOUND = LocateSound.WARM

internal const val MIN_MARK_FONT_SIZE = 16
internal const val MAX_MARK_FONT_SIZE = 32
internal const val DEFAULT_MARK_FONT_SIZE = 24
internal val MARK_CHARS_PER_LINE_OPTIONS = listOf(10, 12, 14)
internal const val DEFAULT_MARK_CHARS_PER_LINE = 12

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("impression", Context.MODE_PRIVATE)

    var longPressVoice by mutableStateOf(prefs.getBoolean(KEY_LONG_PRESS_VOICE, true))
        private set

    var autoHideNotebookOnEnterStage by mutableStateOf(prefs.getBoolean(KEY_AUTO_HIDE_NOTEBOOK, true))
        private set

    var gazeBloomEnabled by mutableStateOf(prefs.getBoolean(KEY_GAZE_BLOOM, true))
        private set

    var onboardingCoachmarkDone by mutableStateOf(prefs.getBoolean(KEY_COACHMARK_DONE, false))
        private set

    var markCharsPerLine by mutableIntStateOf(
        prefs.getInt(KEY_MARK_CHARS_PER_LINE, DEFAULT_MARK_CHARS_PER_LINE)
            .let { saved -> MARK_CHARS_PER_LINE_OPTIONS.minByOrNull { abs(it - saved) } }
            ?: DEFAULT_MARK_CHARS_PER_LINE,
    )
        private set

    var markFontSize by mutableIntStateOf(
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

    var locateSound by mutableStateOf(
        runCatching {
            LocateSound.valueOf(
                prefs.getString(KEY_LOCATE_SOUND, DEFAULT_LOCATE_SOUND.name)
                    ?: DEFAULT_LOCATE_SOUND.name,
            )
        }.getOrDefault(DEFAULT_LOCATE_SOUND),
    )
        private set

    fun updateLongPressVoice(enabled: Boolean) {
        longPressVoice = enabled
        prefs.edit().putBoolean(KEY_LONG_PRESS_VOICE, enabled).apply()
    }

    fun updateAutoHideNotebookOnEnterStage(enabled: Boolean) {
        autoHideNotebookOnEnterStage = enabled
        prefs.edit().putBoolean(KEY_AUTO_HIDE_NOTEBOOK, enabled).apply()
    }

    fun updateGazeBloomEnabled(enabled: Boolean) {
        gazeBloomEnabled = enabled
        prefs.edit().putBoolean(KEY_GAZE_BLOOM, enabled).apply()
    }

    fun markOnboardingCoachmarkDone() {
        if (onboardingCoachmarkDone) return
        onboardingCoachmarkDone = true
        prefs.edit().putBoolean(KEY_COACHMARK_DONE, true).apply()
    }

    fun updateMarkCharsPerLine(chars: Int) {
        val snapped = MARK_CHARS_PER_LINE_OPTIONS.minByOrNull { abs(it - chars) }
            ?: DEFAULT_MARK_CHARS_PER_LINE
        if (markCharsPerLine == snapped) return
        markCharsPerLine = snapped
        prefs.edit().putInt(KEY_MARK_CHARS_PER_LINE, snapped).apply()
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

    fun updateLocateSound(sound: LocateSound) {
        if (locateSound == sound) return
        locateSound = sound
        prefs.edit().putString(KEY_LOCATE_SOUND, sound.name).apply()
    }

    private companion object {
        const val KEY_LONG_PRESS_VOICE = "long_press_voice"
        const val KEY_AUTO_HIDE_NOTEBOOK = "auto_hide_notebook_on_enter_stage"
        const val KEY_GAZE_BLOOM = "gaze_bloom_enabled"
        const val KEY_COACHMARK_DONE = "onboarding_coachmark_done"
        const val KEY_MARK_FONT_SIZE = "mark_font_size"
        const val KEY_MARK_CHARS_PER_LINE = "mark_chars_per_line"
        const val KEY_PANEL_MATERIAL = "panel_material"
        const val KEY_LOCATE_SOUND = "locate_sound"
    }
}
