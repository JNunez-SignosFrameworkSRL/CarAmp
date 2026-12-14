package com.junior0310.caramp.ui.view

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.junior0310.caramp.services.remote.RemoteClient
import com.junior0310.caramp.services.remote.RemoteCommand
import com.junior0310.caramp.services.remote.RemoteState
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.helpers.Assets
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.utils.DurationUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// BigCar: phone remote control. Lists the CarAmp TV boxes on the Wi-Fi, pairs with the code the TV
// shows, then works as a remote: what plays on the TV, seek, previous / next, folder jump, volume.
// While linked the whole phone is the TV's controller (RemoteClient controller mode).

@Serializable
object RemoteViewRoute

private const val POLL_MS = 1000L
// BigCar: the picture is the TV's business; here it only names the song (was 0.7, half now).
private const val ARTWORK_WIDTH_SHARE = 0.35f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteView(context: ViewContext) {
    val t = context.core.t
    val client = context.core.remoteClient
    val connected by client.connected.collectAsState()
    val scope = rememberCoroutineScope()
    val androidContext = LocalContext.current
    var pairing by remember { mutableStateOf<RemoteClient.Device?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(androidContext, text, Toast.LENGTH_SHORT).show()

    fun handle(device: RemoteClient.Device, result: RemoteClient.ConnectResult) {
        when (result) {
            RemoteClient.ConnectResult.Connected -> pairing = null
            RemoteClient.ConnectResult.NeedsCode -> pairing = device
            RemoteClient.ConnectResult.WrongCode -> toast(t.RemoteWrongCode)
            RemoteClient.ConnectResult.Unreachable -> toast(t.RemoteUnreachable)
        }
    }

    fun connect(device: RemoteClient.Device) {
        if (busy) return
        busy = true
        scope.launch {
            handle(device, client.connect(device))
            busy = false
        }
    }

    DisposableEffect(Unit) {
        client.startDiscovery()
        onDispose { client.stopDiscovery() }
    }
    // Reconnect quietly to the last box (it keeps its token); if it moved or is off, the list shows.
    LaunchedEffect(Unit) {
        if (client.connected.value == null) {
            client.lastDevice?.let { last ->
                if (client.connect(last) == RemoteClient.ConnectResult.NeedsCode) pairing = last
            }
        }
    }
    // BigCar: in controller mode RemoteClient already reads the box every second; this loop is only
    // for a link without it (testing against this same device).
    val casting by client.casting.collectAsState()
    LaunchedEffect(connected, casting) {
        if (connected != null && !casting) {
            while (true) {
                client.refresh()
                delay(POLL_MS)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text(t.RemoteControl)
                    }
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
                    IconButtonPlaceholder()
                },
            )
        },
        content = { contentPadding ->
            Column(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                val device = connected
                if (device == null) {
                    RemoteDeviceList(context, busy, onPick = ::connect) { address ->
                        if (!busy) {
                            busy = true
                            scope.launch {
                                val found = client.deviceAt(address)
                                if (found == null) toast(t.RemoteNotFound) else handle(found, client.connect(found))
                                busy = false
                            }
                        }
                    }
                } else {
                    RemoteControls(context, device, ::toast)
                }
            }
        },
    )

    pairing?.let { device ->
        var code by remember(device) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pairing = null },
            icon = { Icon(FaIcons.Tv, null) },
            title = { Text(device.name) },
            text = {
                Column {
                    Text(t.RemotePairHint)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { value -> code = value.filter { it.isDigit() }.take(PAIR_CODE_MAX) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineMedium,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = code.isNotEmpty() && !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            handle(device, client.pair(device, code))
                            code = ""
                            busy = false
                        }
                    },
                ) {
                    Text(t.RemotePair)
                }
            },
            dismissButton = {
                TextButton(onClick = { pairing = null }) {
                    Text(t.Cancel)
                }
            },
        )
    }
}

private const val PAIR_CODE_MAX = 6

@Composable
private fun RemoteDeviceList(
    context: ViewContext,
    busy: Boolean,
    onPick: (RemoteClient.Device) -> Unit,
    onAddress: (String) -> Unit,
) {
    val t = context.core.t
    val client = context.core.remoteClient
    val devices by client.devices.collectAsState()
    val searching by client.searching.collectAsState()
    var address by remember { mutableStateOf(client.lastDevice?.address ?: "") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            t.RemoteSearching,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        if (searching || busy) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
        }
    }
    Spacer(Modifier.height(8.dp))
    devices.forEach { device ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = !busy) { onPick(device) }
                .padding(vertical = 12.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FaIcons.Tv, null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    device.address,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider()
    }
    if (devices.isEmpty()) {
        Text(
            t.RemoteSearchingHint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(24.dp))
    OutlinedTextField(
        value = address,
        onValueChange = { address = it.trim() },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(t.RemoteAddressHint) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    Spacer(Modifier.height(8.dp))
    Button(
        enabled = address.isNotBlank() && !busy,
        onClick = { onAddress(address) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(t.RemoteConnect)
    }
}

@Composable
private fun RemoteControls(
    context: ViewContext,
    device: RemoteClient.Device,
    toast: (String) -> Unit,
) {
    val t = context.core.t
    val client = context.core.remoteClient
    val scope = rememberCoroutineScope()
    val state by client.state.collectAsState()
    val current = state ?: RemoteState()
    val casting by client.casting.collectAsState()
    var seekDrag by remember { mutableStateOf<Float?>(null) }
    var volumeDrag by remember { mutableStateOf<Float?>(null) }

    fun send(action: String, value: Double = 0.0) {
        scope.launch {
            if (!client.command(action, value)) toast(t.RemoteUnreachable)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(FaIcons.Tv, null, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            device.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // BigCar: leaving pauses the TV (it no longer plays on its own after the phone lets go).
        TextButton(onClick = { scope.launch { client.leave(continueHere = false) } }) {
            Icon(FaIcons.Unlink, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(t.RemoteDisconnect)
        }
    }
    Spacer(Modifier.height(12.dp))

    val placeholder = painterResource(Assets.getPlaceholderId(context.core))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = client.artworkUrl(current),
            contentDescription = null,
            placeholder = placeholder,
            error = placeholder,
            fallback = placeholder,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(ARTWORK_WIDTH_SHARE)
                .widthIn(max = 420.dp)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp)),
        )
    }
    Spacer(Modifier.height(16.dp))
    Text(
        current.title ?: t.RemoteNothingPlaying,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    current.artist?.let {
        Text(
            it,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(12.dp))

    if (!current.live && current.durationMs > 0) {
        val duration = current.durationMs.toFloat()
        Slider(
            value = (seekDrag ?: current.positionMs.toFloat()).coerceIn(0f, duration),
            onValueChange = { seekDrag = it },
            onValueChangeFinished = {
                seekDrag?.let { send(RemoteCommand.SEEK, it.toDouble()) }
                seekDrag = null
            },
            valueRange = 0f..duration,
        )
        Row {
            Text(
                DurationUtils.formatMs((seekDrag?.toLong() ?: current.positionMs)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(DurationUtils.formatMs(current.durationMs), style = MaterialTheme.typography.labelLarge)
        }
    }
    Spacer(Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RemoteButton(FaIcons.KeyboardDoubleArrowLeft, current.canFolder) {
            send(RemoteCommand.FOLDER_PREVIOUS)
        }
        RemoteButton(FaIcons.SkipPrevious) { send(RemoteCommand.PREVIOUS) }
        FilledIconButton(
            onClick = { send(RemoteCommand.TOGGLE) },
            modifier = Modifier.size(80.dp),
        ) {
            Icon(
                if (current.playing) FaIcons.Pause else FaIcons.PlayArrow,
                null,
                modifier = Modifier.size(36.dp),
            )
        }
        RemoteButton(FaIcons.SkipNext) { send(RemoteCommand.NEXT) }
        RemoteButton(FaIcons.KeyboardDoubleArrowRight, current.canFolder) {
            send(RemoteCommand.FOLDER_NEXT)
        }
    }
    Spacer(Modifier.height(16.dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(FaIcons.VolumeUp, null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Slider(
            value = volumeDrag ?: current.volume,
            onValueChange = { volumeDrag = it },
            onValueChangeFinished = {
                volumeDrag?.let { send(RemoteCommand.VOLUME, it.toDouble()) }
                volumeDrag = null
            },
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.height(16.dp))

    // BigCar: no "send" button any more: while linked, whatever plays on the phone goes to the TV
    // by itself. Instead, the way back: the same song continues on the phone from where the TV was.
    if (casting) {
        Button(
            onClick = { scope.launch { client.leave(continueHere = true) } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(FaIcons.Smartphone, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(t.RemoteContinueHere)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            t.RemoteCastingHint,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun RemoteButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) {
        Icon(icon, null, modifier = Modifier.size(28.dp))
    }
}

// BigCar: on the TV, the code a phone must type to pair. Drawn over the whole app while it lasts.
@Composable
fun RemotePairingOverlay(context: ViewContext) {
    val code by context.core.remoteServer.pairingCode.collectAsState()
    val shown = code ?: return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(FaIcons.Tv, null, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(12.dp))
                Text(context.core.t.RemotePairCode, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    shown,
                    fontSize = 72.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 8.sp,
                    maxLines = 1,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    context.core.t.RemotePairCodeHint,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
