package com.junior0310.caramp.ui.components

import androidx.compose.runtime.Composable
import com.junior0310.caramp.services.groove.Playlist
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun PlaylistInformationDialog(
    context: ViewContext,
    playlist: Playlist,
    onDismissRequest: () -> Unit,
) {
    InformationDialog(
        context,
        content = {
            InformationKeyValue(context.core.t.Id) {
                LongPressCopyableText(context, playlist.id)
            }
            InformationKeyValue(context.core.t.Title) {
                LongPressCopyableText(context, playlist.title)
            }
            InformationKeyValue(context.core.t.TrackCount) {
                LongPressCopyableText(context, playlist.numberOfTracks.toString())
            }
            InformationKeyValue(context.core.t.PlaylistStoreLocation) {
                LongPressCopyableText(
                    context,
                    when {
                        playlist.isLocal -> context.core.t.LocalStorage
                        else -> context.core.t.AppBuiltIn
                    }
                )
            }
            playlist.path?.let {
                InformationKeyValue(context.core.t.Path) {
                    LongPressCopyableText(context, it)
                }
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
