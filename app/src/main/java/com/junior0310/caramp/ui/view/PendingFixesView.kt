package com.junior0310.caramp.ui.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.PendingFixes
import com.junior0310.caramp.ui.components.ConfirmationDialog
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import kotlinx.serialization.Serializable

@Serializable
object PendingFixesViewRoute

/**
 * BigCar: hidden "Arreglos pendientes" screen (hold Settings -> Actualizaciones for 5 s): write a
 * fix to do later, and read / edit / delete the ones already written, newest first, as cards. The
 * list is `Pendientes/PendingFixes.md` in Nextcloud (see services/PendingFixes.kt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingFixesView(context: ViewContext) {
    val t = context.core.t
    val pending = context.core.pendingFixes
    val state by pending.state.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        pending.refresh()
    }

    deleteId?.let { id ->
        ConfirmationDialog(
            context,
            title = { Text(t.Delete) },
            description = { Text(t.PendingFixesDeleteConfirm) },
            onResult = { yes ->
                if (yes) pending.delete(id)
                deleteId = null
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle { Text(t.PendingFixes) }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(onClick = { context.navController.popBackStack() }) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButton(onClick = { pending.refresh() }, enabled = pending.enabled) {
                        Icon(FaIcons.Refresh, null)
                    }
                },
            )
        },
        content = { contentPadding ->
            LazyColumn(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!pending.enabled) {
                    item { Text(t.PendingFixesUnavailable) }
                    return@LazyColumn
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text(t.PendingFixesNew) },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.loading) {
                                LinearProgressIndicator(modifier = Modifier.weight(1f))
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                enabled = draft.isNotBlank(),
                                onClick = {
                                    pending.add(draft)
                                    draft = ""
                                },
                            ) {
                                Text(t.PendingFixesAdd)
                            }
                        }
                        if (state.offline) {
                            Text(
                                t.PendingFixesOffline,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                if (state.fixes.isEmpty() && !state.loading) {
                    item {
                        Text(
                            t.PendingFixesEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.fixes, key = { it.id }) { fix ->
                    FixCard(
                        context = context,
                        fix = fix,
                        notUploaded = fix.id in state.notUploaded,
                        editing = editingId == fix.id,
                        editText = editText,
                        onEditTextChange = { editText = it },
                        onEdit = {
                            editingId = fix.id
                            editText = fix.text
                        },
                        onSave = {
                            pending.edit(fix.id, editText)
                            editingId = null
                        },
                        onCancel = { editingId = null },
                        onDelete = { deleteId = fix.id },
                    )
                }
            }
        },
    )
}

@Composable
private fun FixCard(
    context: ViewContext,
    fix: PendingFixes.Fix,
    notUploaded: Boolean,
    editing: Boolean,
    editText: String,
    onEditTextChange: (String) -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val t = context.core.t
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp, 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val header = buildString {
                append(fix.id)
                if (fix.device.isNotEmpty()) append(" · ").append(fix.device)
                if (notUploaded) append(" · ").append(t.PendingFixesNotUploaded)
            }
            Text(
                header,
                style = MaterialTheme.typography.labelMedium,
                color = if (notUploaded) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editing) {
                OutlinedTextField(
                    value = editText,
                    onValueChange = onEditTextChange,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text(fix.text, style = MaterialTheme.typography.bodyLarge)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (editing) {
                    TextButton(onClick = onCancel) { Text(t.Cancel) }
                    TextButton(onClick = onSave, enabled = editText.isNotBlank()) {
                        Text(t.PendingFixesSave)
                    }
                } else {
                    TextButton(onClick = onDelete) { Text(t.Delete) }
                    TextButton(onClick = onEdit) { Text(t.PendingFixesEdit) }
                }
            }
        }
    }
}
