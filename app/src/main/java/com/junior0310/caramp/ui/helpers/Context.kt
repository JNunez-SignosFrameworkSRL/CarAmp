package com.junior0310.caramp.ui.helpers

import androidx.navigation.NavHostController
import com.junior0310.caramp.MainActivity
import com.junior0310.caramp.Core

data class ViewContext(
    val core: Core,
    val activity: MainActivity,
    val navController: NavHostController,
) {
    companion object {
        fun <T> parameterizedFn(fn: (ViewContext) -> T) = fn
    }
}
