package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.QueueViewRoute
import kotlinx.coroutines.flow.collectLatest

/** BigCar: "Added to queue" with a button to the queue. At the top, clear of the player and the rail. */
@Composable
fun BoxScope.QueueAddedMessage(context: ViewContext) {
    val hostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        // Latest: another song added replaces the message instead of waiting for it.
        context.core.radio.queue.enqueued.collectLatest { count ->
            val result = hostState.showSnackbar(
                message = when (count) {
                    1 -> context.core.t.AddedToQueue
                    else -> context.core.t.XAddedToQueue(count.toString())
                },
                actionLabel = context.core.t.ViewQueue,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                context.navController.navigate(QueueViewRoute) { launchSingleTop = true }
            }
        }
    }

    SnackbarHost(
        hostState,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(top = 8.dp),
    ) {
        Snackbar(
            snackbarData = it,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
            actionColor = MaterialTheme.colorScheme.primary,
        )
    }
}
