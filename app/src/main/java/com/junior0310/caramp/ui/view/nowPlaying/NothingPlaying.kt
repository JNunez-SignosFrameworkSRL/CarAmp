package com.junior0310.caramp.ui.view.nowPlaying

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.junior0310.caramp.ui.components.IconTextBody
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun NothingPlaying(context: ViewContext) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            NowPlayingAppBar(context)
        },
        content = { contentPadding ->
            Box(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                NothingPlayingBody(context)
            }
        }
    )
}

@Composable
fun NothingPlayingBody(context: ViewContext) {
    IconTextBody(
        icon = { modifier ->
            Icon(
                FaIcons.Headphones,
                null,
                modifier = modifier
            )
        },
        content = {
            Text(context.core.t.NothingIsBeingPlayedRightNow)
        }
    )
}
