package com.junior0310.caramp.services.keyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.edit

// BigCar: how Android sees the CarAmp keyboard (enabled / default), the keyboard picker, and the
// fix for updates: while CarAmp is being reinstalled Android drops its keyboard and (on Samsung at
// least) does not switch back afterwards. If the CarAmp keyboard was in use before the update and
// is no longer the default, CarAmp opens the picker once at start so it takes one tap to restore.
// "In use" means it was the current keyboard when the update came: set while it is shown, cleared
// when the user switches to another keyboard (the service is destroyed then; an update kills the
// process without that callback). So switching away on purpose never brings the prompt.
object KeyboardSystem {
    enum class Status { Off, Enabled, Default }

    // Since when the CarAmp keyboard is the current one (0 / missing = it is not).
    private const val DEFAULT_SINCE = "keyboard_default_since"
    // Older key with the same idea but never cleared; removed on sight.
    private const val LEGACY_LAST_ACTIVE_AT = "keyboard_last_active_at"
    // lastUpdateTime of the install for which the restore prompt was already shown.
    private const val RESTORE_HANDLED_FOR = "keyboard_restore_handled_for"
    // Wait for the activity window to have focus (the picker needs it).
    private const val RESTORE_DELAY_MS = 1200L

    private fun serviceName() = CarKeyboardService::class.java.name

    fun status(context: Context): Status {
        val imm = context.getSystemService(InputMethodManager::class.java) ?: return Status.Off
        val enabled = imm.enabledInputMethodList.any {
            it.packageName == context.packageName && it.serviceName == serviceName()
        }
        if (!enabled) return Status.Off
        val default = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull()?.let { ComponentName.unflattenFromString(it) }
        val isDefault = default?.packageName == context.packageName &&
            default.className == serviceName()
        return if (isDefault) Status.Default else Status.Enabled
    }

    fun showPicker(context: Context) {
        context.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }

    fun markActive(context: Context) {
        val prefs = KeyboardPrefs.prefs(context)
        if (prefs.getLong(DEFAULT_SINCE, 0L) == 0L) {
            prefs.edit { putLong(DEFAULT_SINCE, System.currentTimeMillis()) }
        }
    }

    fun markInactive(context: Context) {
        KeyboardPrefs.prefs(context).edit { remove(DEFAULT_SINCE) }
    }

    /** Call when the app comes to the front; shows [message] and the picker at most once per update. */
    fun restoreAfterUpdate(activity: Activity, message: String) {
        val prefs = KeyboardPrefs.prefs(activity)
        if (prefs.contains(LEGACY_LAST_ACTIVE_AT)) prefs.edit { remove(LEGACY_LAST_ACTIVE_AT) }
        val defaultSince = prefs.getLong(DEFAULT_SINCE, 0L)
        if (defaultSince == 0L) return
        val updatedAt = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).lastUpdateTime
        }.getOrNull() ?: return
        if (defaultSince >= updatedAt) return
        if (prefs.getLong(RESTORE_HANDLED_FOR, 0L) == updatedAt) return
        if (status(activity) != Status.Enabled) return
        // Cleared here: picking CarAmp in the picker sets it again (markActive); picking another
        // keyboard means the user no longer wants it, so no prompt after the next update.
        prefs.edit {
            putLong(RESTORE_HANDLED_FOR, updatedAt)
            remove(DEFAULT_SINCE)
        }
        activity.window.decorView.postDelayed({
            if (activity.isFinishing || activity.isDestroyed) return@postDelayed
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
            showPicker(activity)
        }, RESTORE_DELAY_MS)
    }
}
