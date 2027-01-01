package app.chronik.chronik_app.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.chronik.chronik_app.AppContainer
import app.chronik.chronik_app.BuildConfig
import app.chronik.chronik_app.data.allRecipes
import app.chronik.chronik_app.data.PhotoAttachment
import app.chronik.chronik_app.data.Recording
import app.chronik.chronik_app.data.Recipe
import app.chronik.chronik_app.data.RecordingStatus
import app.chronik.chronik_app.data.TranscriptSegment
import app.chronik.chronik_app.data.recipeById
import app.chronik.chronik_app.ui.components.CloudPill
import app.chronik.chronik_app.ui.components.ChronikCard
import app.chronik.chronik_app.ui.components.EmptyState
import app.chronik.chronik_app.ui.components.ErrorBanner
import app.chronik.chronik_app.ui.components.MarkdownBlocks
import app.chronik.chronik_app.ui.components.PhotoImage
import app.chronik.chronik_app.ui.components.StatusPill
import app.chronik.chronik_app.ui.components.ThinProgress
import app.chronik.chronik_app.ui.recipes.recipeIcon
import app.chronik.chronik_app.util.TimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    container: AppContainer,
    recordingId: String,
    onBack: () -> Unit
) {
    val vm: DetailViewModel = viewModel(
        key = "detail_$recordingId",
        factory = viewModelFactory {
            initializer { DetailViewModel(container, recordingId) }
        }
    )
    val recording by vm.recording.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val warning by vm.warning.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler { onBack() }

    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }
    LaunchedEffect(notice) {
        notice?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearNotice()
        }
    }

    val current = recording
    if (current == null) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Recording not found", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onBack) { Text("Back to library") }
            }
        }
        return
    }

    DetailContent(
        container = container,
        recording = current,
        vm = vm,
        busy = busy,
        onBack = onBack,
        snackbarHostState = snackbarHostState
    )

    if (warning != null) {
        AlertDialog(
            onDismissRequest = { vm.clearWarning() },
            title = { Text("Backup warning") },
            text = { Text(warning.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { vm.clearWarning() }) { Text("OK") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailContent(
    container: AppContainer,
    recording: Recording,
    vm: DetailViewModel,
    busy: String?,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioFile = remember(recording.audioFile) { container.library.audioFile(recording) }
    var menuOpen by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showRecipePicker by remember { mutableStateOf(false) }
    var showVersions by remember { mutableStateOf(false) }
    var viewingPhoto by remember { mutableStateOf<PhotoAttachment?>(null) }
    var editingSpeaker by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var actualDuration by remember { mutableLongStateOf(recording.durationMs.coerceAtLeast(1L)) }

    val player = remember(recording.id) {
        ExoPlayer.Builder(context).build()
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(player, audioFile) {
        if (audioFile.exists()) {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(audioFile)))
            player.prepare()
        }
        while (true) {
            isPlaying = player.isPlaying
            position = player.currentPosition.coerceAtLeast(0L)
            val duration = player.duration
            if (duration > 0 && duration < Long.MAX_VALUE / 2) actualDuration = duration
            delay(250)
        }
    }
    val seekTo: (Long) -> Unit = { ms ->
        if (audioFile.exists()) {
            player.seekTo(ms.coerceAtLeast(0L))
            player.play()
        }
    }

    fun shareZip() {
        scope.launch {
            try {
                val zip = container.exporter.exportZip(recording)
                val uri = FileProvider.getUriForFile(
                    context,
                    BuildConfig.APPLICATION_ID + ".files",
                    zip
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Chronik bundle"))
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.message ?: "Export failed.")
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRename = true }
                        .padding(vertical = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = recording.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(5.dp))
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Rename recording",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = "${TimeFormat.dateTime(recording.createdAt)} · ${TimeFormat.duration(recording.durationMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { showVersions = true }) {
                    Icon(Icons.Rounded.History, contentDescription = "Versions")
                }
                if (busy == "backup") {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp).padding(end = 6.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                } else {
                    IconButton(onClick = { vm.backup() }) {
                        Icon(
                            if (recording.backedUpAt != null) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                            contentDescription = "Back up to Nextcloud"
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Export bundle (.zip)") },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                shareZip()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Back up to Nextcloud") },
                            leadingIcon = { Icon(Icons.Rounded.CloudUpload, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                vm.backup()
                            }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete recording") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                showDelete = true
                            }
                        )
                    }
                }
            }

            if (busy == "transcribe" || busy == "generate" || busy == "chat") {
                ThinProgress(modifier = Modifier.padding(horizontal = 20.dp))
            }

            Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                AudioPlayerCard(
                    recording = recording,
                    isPlaying = isPlaying,
                    position = position,
                    duration = actualDuration,
                    onToggle = {
                        if (isPlaying) {
                            player.pause()
                        } else {
                            if (position >= actualDuration - 500L) player.seekTo(0L)
                            player.play()
                        }
                    },
                    onSeek = { value ->
                        if (audioFile.exists()) player.seekTo(value.coerceAtLeast(0L))
                    }
                )
            }

            if (recording.photos.isNotEmpty()) {
                PhotoFilmstrip(
                    recording = recording,
                    container = container,
                    onOpen = { viewingPhoto = it }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailTab(
                    text = "Summary",
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                DetailTab(
                    text = "Transcript",
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    modifier = Modifier.weight(1f)
                )
                DetailTab(
                    text = "Chat",
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    modifier = Modifier.weight(1f)
                )
            }

            recording.error?.takeIf { busy == null }?.let { message ->
                ErrorBanner(
                    message,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when (tab) {
                    0 -> SummaryPane(
                        recording = recording,
                        busy = busy,
                        onRecipe = { showRecipePicker = true },
                        onGenerate = { vm.generate(recording.recipeId) },
                        onTranscribe = { vm.transcribe() },
                        onSeek = seekTo
                    )
                    1 -> TranscriptPane(
                        container = container,
                        recording = recording,
                        busy = busy,
                        onTranscribeAgain = { vm.transcribe() },
                        onRenameSpeaker = { editingSpeaker = it },
                        onOpenPhoto = { viewingPhoto = it },
                        onSeek = seekTo
                    )
                    else -> ChatPane(
                        recording = recording,
                        busy = busy,
                        onSend = vm::sendChat,
                        onSeek = seekTo
                    )
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            initial = recording.title,
            onDismiss = { showRename = false },
            onSave = {
                vm.rename(it)
                showRename = false
            }
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete this recording?") },
            text = {
                Text("This removes the audio, transcript, notes and local folder from this device. Existing Nextcloud backups are not touched.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    vm.delete(onBack)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            }
        )
    }

    editingSpeaker?.let { label ->
        var value by remember(label) {
            mutableStateOf(recording.speakers[label] ?: recording.speakerDisplay(label))
        }
        AlertDialog(
            onDismissRequest = { editingSpeaker = null },
            title = { Text("Rename speaker") },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.renameSpeaker(label, value)
                    editingSpeaker = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingSpeaker = null }) { Text("Cancel") }
            }
        )
    }

    if (showRecipePicker) {
        RecipePickerSheet(
            current = recording.recipeId,
            onSelect = {
                vm.setRecipe(it)
                showRecipePicker = false
            },
            onDismiss = { showRecipePicker = false }
        )
    }

    if (showVersions) {
        VersionsSheet(
            recording = recording,
            onSelectSummary = { vm.selectSummaryVersion(it) },
            onSelectTranscript = { vm.selectTranscriptVersion(it) },
            onDismiss = { showVersions = false }
        )
    }

    viewingPhoto?.let { photo ->
        PhotoViewerDialog(
            recording = recording,
            photo = photo,
            container = container,
            onClose = { viewingPhoto = null },
            onSeek = { seekTo(it) }
        )
    }
}

private sealed interface TranscriptRowItem {
    data class Segment(val index: Int, val segment: TranscriptSegment) : TranscriptRowItem
    data class Photo(val photo: PhotoAttachment, val number: Int) : TranscriptRowItem
}

private fun buildTranscriptRows(recording: Recording): List<TranscriptRowItem> {
    val rows = mutableListOf<TranscriptRowItem>()
    val photos = recording.photos.sortedBy { it.offsetMs }
    var photoIndex = 0
    recording.transcript.forEachIndexed { index, segment ->
        while (photoIndex < photos.size && photos[photoIndex].offsetMs <= segment.startMs) {
            rows += TranscriptRowItem.Photo(photos[photoIndex], photoIndex + 1)
            photoIndex++
        }
        rows += TranscriptRowItem.Segment(index, segment)
    }
    while (photoIndex < photos.size) {
        rows += TranscriptRowItem.Photo(photos[photoIndex], photoIndex + 1)
        photoIndex++
    }
    return rows
}

@Composable
private fun PhotoFilmstrip(
    recording: Recording,
    container: AppContainer,
    onOpen: (PhotoAttachment) -> Unit
) {
    val photos = remember(recording.photos) { recording.photos.sortedBy { it.offsetMs } }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Captured moments",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${photos.size} photo${if (photos.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(photos, key = { it.id }) { photo ->
                val file = remember(recording.folderName, photo.fileName) {
                    container.library.photoFile(recording, photo)
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpen(photo) }
                ) {
                    PhotoImage(
                        file = file,
                        contentDescription = "Photo at ${TimeFormat.timestamp(photo.offsetMs)}",
                        modifier = Modifier.fillMaxSize(),
                        maxDimension = 320
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(topEnd = 7.dp),
                        modifier = Modifier.align(Alignment.BottomStart)
                    ) {
                        Text(
                            TimeFormat.timestamp(photo.offsetMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscriptPhotoRow(
    file: File,
    photo: PhotoAttachment,
    number: Int,
    onOpen: () -> Unit,
    onSeek: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = TimeFormat.timestamp(photo.offsetMs),
            modifier = Modifier
                .width(48.dp)
                .clickable { onSeek(photo.offsetMs) },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            onClick = onOpen,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PhotoImage(
                    file = file,
                    contentDescription = "Photo $number at ${TimeFormat.timestamp(photo.offsetMs)}",
                    modifier = Modifier
                        .width(86.dp)
                        .height(58.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    maxDimension = 320
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Photo $number", style = MaterialTheme.typography.titleSmall)
                    Text(
                        photo.userCaption?.takeIf { it.isNotBlank() }
                            ?: "Captured at ${TimeFormat.timestamp(photo.offsetMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = "Open photo",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PhotoViewerDialog(
    recording: Recording,
    photo: PhotoAttachment,
    container: AppContainer,
    onClose: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val file = remember(recording.folderName, photo.fileName) {
        container.library.photoFile(recording, photo)
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            PhotoImage(
                file = file,
                contentDescription = "Photo at ${TimeFormat.timestamp(photo.offsetMs)}",
                modifier = Modifier.fillMaxSize().padding(top = 72.dp, bottom = 116.dp),
                maxDimension = 1600,
                contentScale = ContentScale.Fit
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClose) {
                    Text("Close", color = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    TimeFormat.timestamp(photo.offsetMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    photo.userCaption?.takeIf { it.isNotBlank() }
                        ?: "Photo captured at ${TimeFormat.timestamp(photo.offsetMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    onClick = {
                        onSeek(photo.offsetMs)
                        onClose()
                    },
                    shape = CircleShape,
                    color = Color.White
                ) {
                    Text(
                        "Play from ${TimeFormat.timestamp(photo.offsetMs)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryPane(
    recording: Recording,
    busy: String?,
    onRecipe: () -> Unit,
    onGenerate: () -> Unit,
    onTranscribe: () -> Unit,
    onSeek: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SummaryControls(
                recording = recording,
                busy = busy,
                onRecipe = onRecipe,
                onGenerate = onGenerate,
                onTranscribe = onTranscribe
            )
        }
        if (recording.summary.isNullOrBlank()) {
            item {
                if (recording.transcript.isEmpty()) {
                    EmptyState(
                        icon = Icons.Rounded.Article,
                        title = "No notes yet",
                        body = "Transcribe the recording first. Chronik sends audio to your configured provider only when you tap Transcribe.",
                        actionLabel = "Transcribe now",
                        onAction = onTranscribe,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                } else {
                    EmptyState(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Ready when you are",
                        body = "Choose a recipe above and tap Generate. Chronik writes only from this transcript and cites timestamps you can tap.",
                        actionLabel = "Generate notes",
                        onAction = onGenerate,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        } else {
            item {
                ProvenanceCard(recording)
            }
            item {
                MarkdownBlocks(
                    markdown = recording.summary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                    onTimestampClick = onSeek
                )
            }
        }
    }
}

@Composable
private fun TranscriptPane(
    container: AppContainer,
    recording: Recording,
    busy: String?,
    onTranscribeAgain: () -> Unit,
    onRenameSpeaker: (String) -> Unit,
    onOpenPhoto: (PhotoAttachment) -> Unit,
    onSeek: (Long) -> Unit
) {
    val rows = remember(recording.transcript, recording.photos) { buildTranscriptRows(recording) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (recording.transcript.isEmpty()) {
            item {
                if (busy == "transcribe") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.tertiary
                        )
                        Text(
                            "Transcribing with your speech-to-text provider…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    EmptyState(
                        icon = Icons.Rounded.Subtitles,
                        title = "No transcript yet",
                        body = "Audio stays on this device until you tap Transcribe. Chronik then asks your configured provider for a timestamped transcript and speaker turns.",
                        actionLabel = "Transcribe",
                        onAction = onTranscribeAgain
                    )
                }
            }
        } else {
            item {
                TranscriptHeader(
                    recording = recording,
                    busy = busy,
                    onTranscribeAgain = onTranscribeAgain,
                    onRenameSpeaker = onRenameSpeaker
                )
            }
            items(
                items = rows,
                key = { row ->
                    when (row) {
                        is TranscriptRowItem.Segment -> "seg_${row.index}_${row.segment.startMs}"
                        is TranscriptRowItem.Photo -> "photo_${row.photo.id}"
                    }
                }
            ) { row ->
                when (row) {
                    is TranscriptRowItem.Segment -> {
                        val index = row.index
                        val showSpeaker = index == 0 ||
                            recording.transcript[index - 1].speaker != row.segment.speaker
                        TranscriptRow(
                            recording = recording,
                            segment = row.segment,
                            showSpeaker = showSpeaker,
                            onSeek = onSeek
                        )
                    }
                    is TranscriptRowItem.Photo -> {
                        val file = remember(recording.folderName, row.photo.fileName) {
                            container.library.photoFile(recording, row.photo)
                        }
                        TranscriptPhotoRow(
                            file = file,
                            photo = row.photo,
                            number = row.number,
                            onOpen = { onOpenPhoto(row.photo) },
                            onSeek = onSeek
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatPane(
    recording: Recording,
    busy: String?,
    onSend: (String) -> Unit,
    onSeek: (Long) -> Unit
) {
    var draft by remember(recording.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val sending = busy == "chat"
    val hasSource = recording.hasTranscript || !recording.summary.isNullOrBlank()
    val itemCount = recording.chat.size + if (sending) 1 else 0
    LaunchedEffect(itemCount) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        if (recording.chat.isEmpty() && !sending) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Rounded.ChatBubbleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text("Ask this recording", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (hasSource) {
                        "Ask for decisions, action items, or anything you missed. Answers cite timestamps you can tap."
                    } else {
                        "Transcribe this recording first, then ask questions about it here."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (recording.photos.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${recording.photos.size} photo${if (recording.photos.size == 1) "" else "s"} included as visual context",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        textAlign = TextAlign.Center
                    )
                }
                if (hasSource) {
                    Spacer(Modifier.height(18.dp))
                    listOf(
                        "What decisions were made?",
                        "What are the action items?",
                        "What did I miss?"
                    ).forEach { suggestion ->
                        AssistChip(
                            onClick = { onSend(suggestion) },
                            label = { Text(suggestion) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = recording.chat,
                    key = { message ->
                        message.id.ifBlank {
                            "${message.createdAt}_${message.role}_${message.text.hashCode()}"
                        }
                    }
                ) { message ->
                    ChatBubble(
                        message = message,
                        onSeek = onSeek
                    )
                }
                if (sending) {
                    item { TypingBubble() }
                }
            }
        }
        ChatInputBar(
            draft = draft,
            onDraft = { draft = it },
            enabled = hasSource,
            sending = sending,
            onSend = {
                val question = draft.trim()
                if (question.isNotBlank() && hasSource && !sending) {
                    onSend(question)
                    draft = ""
                }
            }
        )
    }
}

@Composable
private fun ChatBubble(
    message: app.chronik.chronik_app.data.ChatMessage,
    onSeek: (Long) -> Unit
) {
    val user = message.isUser
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (user) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (user) 20.dp else 6.dp,
                bottomEnd = if (user) 6.dp else 20.dp
            ),
            color = if (user) MaterialTheme.colorScheme.tertiaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            if (user) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            } else {
                MarkdownBlocks(
                    markdown = message.text,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    onTimestampClick = onSeek
                )
            }
        }
    }
}

@Composable
private fun TypingBubble() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 6.dp,
                bottomEnd = 20.dp
            ),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    "Reading the transcript…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    draft: String,
    onDraft: (String) -> Unit,
    enabled: Boolean,
    sending: Boolean,
    onSend: () -> Unit
) {
    val canSend = enabled && !sending && draft.isNotBlank()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask about this recording…") },
                enabled = enabled && !sending,
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    disabledBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent
                )
            )
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                modifier = Modifier.size(46.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Icon(Icons.Rounded.Send, contentDescription = "Send question")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionsSheet(
    recording: Recording,
    onSelectSummary: (Int) -> Unit,
    onSelectTranscript: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val summaries = recording.effectiveSummaryVersions().sortedByDescending { it.version }
    val transcripts = recording.effectiveTranscriptVersions().sortedByDescending { it.version }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
        ) {
            Text(
                "Versions",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Text(
                "Switch what the recording shows. Every version stays saved and is included in the backup.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 580.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { VersionSection("Summary notes") }
                if (summaries.isEmpty()) {
                    item {
                        Text(
                            "No summaries yet. Generate notes from the Summary tab.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
                items(summaries, key = { "summary_${it.version}" }) { version ->
                    VersionRow(
                        title = "Summary v${version.version}",
                        subtitle = listOf(
                            version.recipeName.ifBlank { recipeById(version.recipeId).name },
                            version.createdAt.takeIf { it > 0 }?.let { TimeFormat.dateTime(it) }.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        model = listOf(version.model, version.provider)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                            .ifBlank { "Model not recorded" },
                        current = version.version == recording.summaryVersion,
                        onClick = {
                            onSelectSummary(version.version)
                            onDismiss()
                        }
                    )
                }
                item {
                    Spacer(Modifier.height(4.dp))
                    VersionSection("Transcripts")
                }
                if (transcripts.isEmpty()) {
                    item {
                        Text(
                            "No transcripts yet. Transcribe from the Transcript tab.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                    }
                }
                items(transcripts, key = { "transcript_${it.version}" }) { version ->
                    VersionRow(
                        title = "Transcript v${version.version}",
                        subtitle = listOf(
                            "${version.speakerCount} speaker${if (version.speakerCount == 1) "" else "s"}",
                            version.createdAt.takeIf { it > 0 }?.let { TimeFormat.dateTime(it) }.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        model = listOf(version.model, version.provider)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                            .ifBlank { "Model not recorded" },
                        current = version.version == recording.transcriptVersion,
                        onClick = {
                            onSelectTranscript(version.version)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun VersionSection(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@Composable
private fun VersionRow(
    title: String,
    subtitle: String,
    model: String,
    current: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (current) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    model,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            if (current) {
                StatusPill(
                    text = "Current",
                    icon = Icons.Rounded.Check,
                    container = MaterialTheme.colorScheme.primaryContainer,
                    content = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                Text(
                    "Use",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }
}

@Composable
private fun DetailTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AudioPlayerCard(
    recording: Recording,
    isPlaying: Boolean,
    position: Long,
    duration: Long,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val maxDuration = duration.coerceAtLeast(1L)
    ChronikCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(
                    onClick = onToggle,
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary
                    )
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause audio" else "Play audio"
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Recording audio",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Tap timestamps to jump.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CloudPill(
                    backedUp = recording.backedUpAt != null,
                    hasRemote = recording.nextcloudPath != null
                )
            }
            Spacer(Modifier.height(8.dp))
            Slider(
                value = position.coerceIn(0L, maxDuration).toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..maxDuration.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.tertiary,
                    activeTrackColor = MaterialTheme.colorScheme.tertiary,
                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    TimeFormat.duration(position),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    TimeFormat.duration(maxDuration),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SummaryControls(
    recording: Recording,
    busy: String?,
    onRecipe: () -> Unit,
    onGenerate: () -> Unit,
    onTranscribe: () -> Unit
) {
    val recipe = recipeById(recording.recipeId)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChronikCard(onClick = onRecipe, modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Recipe",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            recipe.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Button(
                onClick = onGenerate,
                enabled = busy == null && recording.hasTranscript,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.height(52.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
                Text(if (recording.summary.isNullOrBlank()) "Generate" else "Regenerate")
            }
        }
        if (!recording.hasTranscript && recording.summary.isNullOrBlank()) {
            Text(
                "Transcribe first, then generate notes from the transcript.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val versionCount = recording.effectiveSummaryVersions().size
        if (versionCount > 0) {
            Text(
                "Summary v${maxOf(1, recording.summaryVersion)} · " +
                    if (versionCount == 1) "1 version saved" else "$versionCount versions saved",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (busy == "generate") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    if (recording.photos.isEmpty()) {
                        "Writing notes with your chat provider…"
                    } else {
                        "Writing notes with your chat provider and ${recording.photos.size} photo${if (recording.photos.size == 1) "" else "s"}…"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProvenanceCard(recording: Recording) {
    val version = recording.effectiveSummaryVersions()
        .firstOrNull { it.version == recording.summaryVersion }
    val recipeName = version?.recipeName?.takeIf { it.isNotBlank() }
        ?: recording.summaryProvenance?.substringBefore(" · ")?.takeIf { it.isNotBlank() }
        ?: recipeById(recording.recipeId).name
    val modelLine = run {
        val base = version?.let { current ->
            listOf(current.model, current.provider)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }.orEmpty().ifBlank {
            recording.summaryModel
                ?: recording.summaryProvenance?.split(" · ")?.drop(1)?.joinToString(" · ").orEmpty()
        }
        val photoCount = version?.photoIds?.size ?: 0
        if (photoCount > 0) {
            listOf(base, "$photoCount photo${if (photoCount == 1) "" else "s"}")
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        } else {
            base
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Built from $recipeName",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (modelLine.isNotBlank()) {
                    Text(
                        modelLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptHeader(
    recording: Recording,
    busy: String?,
    onTranscribeAgain: () -> Unit,
    onRenameSpeaker: (String) -> Unit
) {
    val labels = recording.transcript.mapNotNull { it.speaker }.distinct()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Transcript v${maxOf(1, recording.transcriptVersion)}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    recording.transcriptModelLine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (recording.speakerCount > 0) {
                        "${recording.speakerCount} speaker${if (recording.speakerCount == 1) "" else "s"} · tap a name to rename"
                    } else {
                        "No speaker labels. Turn on speaker identification when you next transcribe."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onTranscribeAgain, enabled = busy == null) {
                Text("Transcribe again")
            }
        }
        if (labels.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                labels.forEach { label ->
                    AssistChip(
                        onClick = { onRenameSpeaker(label) },
                        label = { Text(recording.speakerDisplay(label)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TranscriptRow(
    recording: Recording,
    segment: app.chronik.chronik_app.data.TranscriptSegment,
    showSpeaker: Boolean,
    onSeek: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = TimeFormat.timestamp(segment.startMs),
            modifier = Modifier
                .width(48.dp)
                .clickable { onSeek(segment.startMs) },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.tertiary
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (showSpeaker && segment.speaker != null) {
                Text(
                    recording.speakerDisplay(segment.speaker),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            Text(
                text = segment.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipePickerSheet(
    current: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Text(
                "Choose a recipe",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Text(
                "Generating with a different recipe creates a new version of the notes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(allRecipes, key = { it.id }) { recipe ->
                    RecipeChoiceRow(
                        recipe = recipe,
                        selected = recipe.id == current,
                        onClick = { onSelect(recipe.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RecipeChoiceRow(recipe: Recipe, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                recipeIcon(recipe.symbol),
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(recipe.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    recipe.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                StatusPill(text = "Current")
            }
        }
    }
}

@Composable
private fun RenameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename recording") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.isNotBlank()) onSave(value) },
                enabled = value.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
