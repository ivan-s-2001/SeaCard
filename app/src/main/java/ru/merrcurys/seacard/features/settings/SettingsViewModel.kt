package ru.merrcurys.seacard.features.settings

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.merrcurys.seacard.core.prefs.SettingsKeys

/** Only checkout preferences are mutable here; data and brand appearance are not switches. */
class SettingsViewModel(application:Application):AndroidViewModel(application){
    private val prefs=application.getSharedPreferences(SettingsKeys.PREFS_NAME,Context.MODE_PRIVATE)
    private val _keepScreenOn=MutableStateFlow(prefs.getBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,true))
    val keepScreenOn=_keepScreenOn.asStateFlow()
    private val _maxBrightness=MutableStateFlow(prefs.getBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,true))
    val maxBrightness=_maxBrightness.asStateFlow()
    fun setKeepScreenOn(value:Boolean){prefs.edit{putBoolean(SettingsKeys.KEY_KEEP_SCREEN_ON,value)};_keepScreenOn.value=value}
    fun setMaxBrightness(value:Boolean){prefs.edit{putBoolean(SettingsKeys.KEY_MAX_BRIGHTNESS,value)};_maxBrightness.value=value}
}
