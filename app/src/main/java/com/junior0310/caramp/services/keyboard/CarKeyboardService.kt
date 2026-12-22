package com.junior0310.caramp.services.keyboard

import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.keyboard.CarKeyboard
import com.junior0310.caramp.ui.keyboard.EnterKind
import com.junior0310.caramp.ui.keyboard.KeyboardActions
import com.junior0310.caramp.ui.keyboard.KeyboardPage
import com.junior0310.caramp.ui.keyboard.KeyboardState
import com.junior0310.caramp.ui.keyboard.KeyboardStyle
import com.junior0310.caramp.ui.keyboard.ShiftState

// BigCar: CarAmp as a system keyboard (IME). Enabled by the user in Android settings, then usable in
// every app. Draws ui/keyboard/CarKeyboard with Compose; the service provides the lifecycle and
// saved-state owners a ComposeView needs outside an Activity. Runs without Core: the look comes
// from the "settings" prefs (KeyboardPrefs) and updates live when they change.
class CarKeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    private val state = KeyboardState()
    private lateinit var prefs: SharedPreferences
    private var style by mutableStateOf<KeyboardStyle?>(null)

    // Kept as a field: SharedPreferences holds listeners weakly.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applyPrefs()
    }

    private val actions = object : KeyboardActions {
        override fun commit(text: String) {
            currentInputConnection?.commitText(text, 1)
        }

        override fun backspace() {
            val ic = currentInputConnection ?: return
            if (!ic.getSelectedText(0).isNullOrEmpty()) ic.commitText("", 1)
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }

        override fun enter() {
            val info = currentInputEditorInfo
            if (state.enterKind == EnterKind.NewLine || info == null) {
                sendKeyChar('\n')
            } else {
                currentInputConnection?.performEditorAction(
                    info.imeOptions and EditorInfo.IME_MASK_ACTION
                )
            }
        }

        override fun switchKeyboard() {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }

        // BigCar: the text box keeps its text and focus; tapping it opens the keyboard again.
        override fun hide() {
            requestHideSelf(0)
        }
    }

    override fun onCreate() {
        super.onCreate()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        prefs = KeyboardPrefs.prefs(this)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        applyPrefs()
    }

    override fun onDestroy() {
        // BigCar: Android destroys the keyboard service when the user picks another keyboard (an
        // update kills the process instead, with no callback), so this is "no longer the default".
        KeyboardSystem.markInactive(this)
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private fun applyPrefs() {
        style = KeyboardPrefs.readStyle(prefs)
        FaIcons.current.value = KeyboardPrefs.readIconStyle(prefs)
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@CarKeyboardService)
            setViewTreeSavedStateRegistryOwner(this@CarKeyboardService)
            setContent {
                style?.let {
                    CarKeyboard(state, it, actions, Modifier.navigationBarsPadding())
                }
            }
        }
    }

    // The car is portrait, but never switch to the full-screen "extract" editor in landscape.
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        KeyboardSystem.markActive(this)
        if (!restarting) {
            state.page = when (info.inputType and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_DATETIME -> KeyboardPage.Symbols
                else -> KeyboardPage.Letters
            }
            if (state.shift != ShiftState.Locked) state.shift = ShiftState.Off
        }
        state.enterKind = enterKindOf(info)
        updateAutoCaps()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd
        )
        updateAutoCaps()
    }

    /** Shift once at the start of a sentence, as the editor's capitalization flags ask. */
    private fun updateAutoCaps() {
        if (state.shift == ShiftState.Locked) return
        val info = currentInputEditorInfo ?: return
        val ic = currentInputConnection ?: return
        val caps = info.inputType != InputType.TYPE_NULL &&
            ic.getCursorCapsMode(info.inputType) != 0
        state.shift = if (caps) ShiftState.Once else ShiftState.Off
    }

    private fun enterKindOf(info: EditorInfo): EnterKind {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EnterKind.NewLine
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> EnterKind.Go
            EditorInfo.IME_ACTION_SEARCH -> EnterKind.Search
            EditorInfo.IME_ACTION_SEND -> EnterKind.Send
            EditorInfo.IME_ACTION_NEXT -> EnterKind.Next
            EditorInfo.IME_ACTION_DONE -> EnterKind.Done
            else -> EnterKind.NewLine
        }
    }
}
