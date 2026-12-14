package com.junior0310.caramp

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.junior0310.caramp.services.keyboard.KeyboardSystem
import com.junior0310.caramp.ui.components.ScreenTouch
import com.junior0310.caramp.ui.view.BaseView
import com.junior0310.caramp.utils.Logger

class MainActivity : ComponentActivity() {
    private var gCore: Core? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ignition: ActivityIgnition by viewModels()
        if (savedInstanceState == null) {
            installSplashScreen().apply {
                setKeepOnScreenCondition { !ignition.ready.value }
            }
        }

        Thread.setDefaultUncaughtExceptionHandler { _, err ->
            Logger.error("MainActivity", "uncaught exception", err)
            ErrorActivity.start(this, err)
            finish()
        }

        val core: Core by viewModels()
        core.permission.handle(this)
        gCore = core
        core.emitActivityReady()
        attachHandlers()

        enableEdgeToEdge()
        setContent {
            LaunchedEffect(LocalContext.current) {
                ignition.emitReady()
            }
            BaseView(core = core, activity = this)
        }
    }

    // BigCar: the floating controls appear only while CarAmp is fully hidden (not in a split screen).
    // BigCar: every touch, whatever view takes it, wakes the fullscreen edge bars (ScreenTouch).
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        ScreenTouch.onTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onStart() {
        super.onStart()
        gCore?.floatingControls?.onAppVisible()
        // BigCar: after an update Android may have dropped the CarAmp keyboard; offer it back once.
        gCore?.let { KeyboardSystem.restoreAfterUpdate(this, it.t.KeyboardRestoreHint) }
    }

    override fun onStop() {
        super.onStop()
        gCore?.floatingControls?.onAppHidden()
    }

    override fun onPause() {
        super.onPause()
        gCore?.emitActivityPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        gCore?.emitActivityDestroy()
    }

    private fun attachHandlers() {
        gCore?.closeApp = {
            finish()
        }
    }
}
