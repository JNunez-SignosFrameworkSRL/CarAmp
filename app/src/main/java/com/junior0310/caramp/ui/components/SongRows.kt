package com.junior0310.caramp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

// BigCar: a song in a list that can be reordered. [index] is its place in the saved order and [key]
// stays with it while it is dragged, also when the same song is there twice.
data class SongRow(val key: String, val songId: String, val index: Int)

/** BigCar: the order on screen; while dragging it runs ahead of the saved one. */
class SongRows {
    private var source: List<String>? = null
    var rows by mutableStateOf(emptyList<SongRow>())
        private set

    fun sync(songIds: List<String>) {
        if (songIds == source) return
        source = songIds
        val seen = mutableMapOf<String, Int>()
        rows = songIds.mapIndexed { i, id ->
            val count = seen.merge(id, 1, Int::plus)
            SongRow("$id#$count", id, i)
        }
    }

    fun move(fromKey: Any, toKey: Any) {
        val from = rows.indexOfFirst { it.key == fromKey }
        val to = rows.indexOfFirst { it.key == toKey }
        if (from < 0 || to < 0) return
        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Where the row started and where it was dropped; null if it did not move. */
    fun droppedAt(key: String): Pair<Int, Int>? {
        val to = rows.indexOfFirst { it.key == key }
        val from = rows.getOrNull(to)?.index ?: return null
        return (from to to).takeIf { from != to }
    }
}

@Composable
fun rememberSongRows(songIds: List<String>): SongRows {
    val songRows = remember { SongRows() }
    songRows.sync(songIds)
    return songRows
}

@Composable
fun rememberSongRowsDragState(listState: LazyListState, songRows: SongRows) =
    rememberReorderableLazyListState(listState) { from, to -> songRows.move(from.key, to.key) }

/** BigCar: press and hold [row], then drag it up or down. */
@Composable
fun LazyItemScope.DraggableSongRow(
    dragState: ReorderableLazyListState,
    songRows: SongRows,
    row: SongRow,
    enabled: Boolean = true,
    onDrop: (from: Int, to: Int) -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    ReorderableItem(dragState, key = row.key, enabled = enabled) { dragging ->
        Box(
            modifier = Modifier
                .background(
                    if (dragging) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                    RoundedCornerShape(12.dp),
                )
                .longPressDraggableHandle(
                    enabled = enabled,
                    onDragStarted = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                    onDragStopped = {
                        songRows.droppedAt(row.key)?.let { (from, to) -> onDrop(from, to) }
                    },
                )
        ) {
            content()
        }
    }
}
