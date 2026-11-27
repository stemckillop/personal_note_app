package com.squishy.mynotesapp.ui.notes

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.squishy.mynotesapp.data.local.NoteEntity
import com.squishy.mynotesapp.data.local.NoteGroupEntity
import com.squishy.mynotesapp.data.local.NoteType
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.squishy.mynotesapp.data.settings.NoteLayout
import com.squishy.mynotesapp.integration.CreateTaskFromNote
import com.squishy.mynotesapp.integration.TaskAppContract
import com.squishy.mynotesapp.ui.security.Biometrics
import com.squishy.mynotesapp.ui.security.rememberBiometricAuthenticator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Which dialog (if any) is on screen. */
private sealed interface DialogState {
    data object AddGroup : DialogState
    data class EditGroup(val group: NoteGroupEntity) : DialogState
    data class DeleteGroup(val group: NoteGroupEntity) : DialogState
    data object NewTextNote : DialogState
    data class EditNote(val note: NoteEntity) : DialogState
    data class DeleteNote(val note: NoteEntity) : DialogState
    data class ViewImage(val note: NoteEntity) : DialogState
}

@Composable
fun NotesScreen(viewModel: NotesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val recordingStartedAt by viewModel.recordingStartedAt.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val biometrics = rememberBiometricAuthenticator()
    var dialog by remember { mutableStateOf<DialogState?>(null) }
    var fabExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    fun showMessage(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    /** Runs [onSuccess] only after a successful fingerprint / screen-lock check. */
    fun authenticate(title: String, subtitle: String?, onSuccess: () -> Unit) {
        biometrics.authenticate(title, subtitle, onSuccess) { error -> error?.let(::showMessage) }
    }

    fun unlock(group: NoteGroupEntity, then: () -> Unit = {}) {
        authenticate("Unlock \u201c${group.name}\u201d", "Use your fingerprint to see this tab") {
            viewModel.unlockGroup(group.id)
            then()
        }
    }

    // Ask for the fingerprint as soon as a locked tab is shown (including when coming back to the app).
    LaunchedEffect(state.selectedGroupId, state.isLocked) {
        val group = state.selectedGroup ?: return@LaunchedEffect
        if (!state.isLocked) return@LaunchedEffect
        lifecycleOwner.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        unlock(group)
    }

    // --- Activity result launchers -----------------------------------------------------------
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        viewModel.onImagePicked(it)
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) {
        viewModel.onCameraResult(it)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            viewModel.startRecording()
        } else {
            Toast.makeText(context, "Microphone permission is needed for voice memos", Toast.LENGTH_SHORT).show()
        }
    }
    val createTask = rememberLauncherForActivityResult(CreateTaskFromNote()) { viewModel.onTaskAppResult(it) }
    val shareNote = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        viewModel.onShareSheetClosed()
    }

    fun startVoiceMemo() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.startRecording() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun sendToTaskApp(note: NoteEntity) {
        viewModel.beforeExternalActivity()
        if (TaskAppContract.isTaskAppInstalled(context)) {
            createTask.launch(note)
        } else {
            shareNote.launch(TaskAppContract.shareIntent(note, "No task app found \u2013 share the note instead"))
        }
    }

    fun toggleLayout() {
        viewModel.setLayout(if (state.layout == NoteLayout.GRID) NoteLayout.LIST else NoteLayout.GRID)
    }

    // --- Layout ------------------------------------------------------------------------------
    Scaffold(
        topBar = {
            GroupTabs(
                groups = state.groups,
                selectedIndex = state.selectedIndex,
                isUnlocked = state::isUnlocked,
                layout = state.layout,
                hideActioned = state.hideActioned,
                onSelect = { viewModel.selectGroup(it.id) },
                onLongPress = { group ->
                    // Editing (or deleting) a locked tab needs the fingerprint first.
                    if (state.isUnlocked(group)) {
                        dialog = DialogState.EditGroup(group)
                    } else {
                        unlock(group) { dialog = DialogState.EditGroup(group) }
                    }
                },
                onToggleLayout = ::toggleLayout,
                onAddGroup = { dialog = DialogState.AddGroup },
                onHideActionedChange = viewModel::setHideActioned,
            )
        },
        floatingActionButton = {
            if (!state.isLocked) {
                AddNoteFab(
                    expanded = fabExpanded,
                    onExpandedChange = { fabExpanded = it },
                    onText = { dialog = DialogState.NewTextNote },
                    onGallery = {
                        viewModel.beforeExternalActivity()
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onCamera = { takePicture.launch(viewModel.prepareCameraCapture()) },
                    onVoice = ::startVoiceMemo,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val selected = state.selectedGroup
            when {
                state.isLocked && selected != null -> LockedGroup(
                    groupName = selected.name,
                    onUnlock = { unlock(selected) },
                )
                !state.isLoading && state.notes.isEmpty() -> EmptyGroup(
                    groupName = selected?.name.orEmpty(),
                    hiddenActionedCount = state.hiddenActionedCount,
                    onShowActioned = { viewModel.setHideActioned(false) },
                )
                else -> LazyVerticalStaggeredGrid(
                    columns = if (state.layout == NoteLayout.LIST) {
                        StaggeredGridCells.Fixed(1)
                    } else {
                        StaggeredGridCells.Adaptive(minSize = 160.dp)
                    },
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalItemSpacing = 12.dp,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.notes, key = { it.id }) { note ->
                        NoteCard(
                            note = note,
                            playback = playback,
                            onActionedChange = { checked ->
                                viewModel.setActioned(note, checked)
                                // With "Hide actioned notes" on the card disappears, so offer a way back.
                                if (checked && state.hideActioned) {
                                    scope.launch {
                                        val result = snackbar.showSnackbar(
                                            message = "Note actioned and hidden",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short,
                                        )
                                        if (result == SnackbarResult.ActionPerformed) viewModel.setActioned(note, false)
                                    }
                                }
                            },
                            onEdit = { dialog = DialogState.EditNote(note) },
                            onDelete = { dialog = DialogState.DeleteNote(note) },
                            onOpenImage = { dialog = DialogState.ViewImage(note) },
                            onTogglePlayback = { viewModel.togglePlayback(note) },
                            onSendToTaskApp = { sendToTaskApp(note) },
                            loadImage = viewModel::imageModel,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }

            // Scrim that closes the FAB menu when tapping elsewhere.
            if (fabExpanded && !state.isLocked) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.25f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { fabExpanded = false },
                )
            }
        }
    }

    // --- Dialogs -----------------------------------------------------------------------------
    recordingStartedAt?.let { startedAt ->
        RecordingDialog(
            startedAt = startedAt,
            onStop = { viewModel.stopRecording(save = true) },
            onCancel = { viewModel.stopRecording(save = false) },
        )
    }

    when (val d = dialog) {
        null -> Unit
        DialogState.AddGroup -> GroupNameDialog(
            title = "New tab",
            initialName = "",
            initialSecure = false,
            secureAvailable = remember { Biometrics.isAvailable(context) },
            confirmLabel = "Add",
            onConfirm = { name, secure ->
                if (secure) {
                    authenticate("Lock \u201c${name.trim()}\u201d", "Confirm it\u2019s you to lock this tab") {
                        viewModel.addGroup(name, secure = true)
                        dialog = null
                    }
                } else {
                    viewModel.addGroup(name, secure = false)
                    dialog = null
                }
            },
            onDismiss = { dialog = null },
        )
        is DialogState.EditGroup -> GroupNameDialog(
            title = "Edit tab",
            initialName = d.group.name,
            initialSecure = d.group.isSecure,
            secureAvailable = remember { Biometrics.isAvailable(context) },
            confirmLabel = "Save",
            onConfirm = { name, secure ->
                if (secure != d.group.isSecure) {
                    val action = if (secure) "lock" else "remove the lock from"
                    authenticate("Confirm it\u2019s you", "Needed to $action \u201c${d.group.name}\u201d") {
                        viewModel.updateGroup(d.group, name, secure)
                        dialog = null
                    }
                } else {
                    viewModel.updateGroup(d.group, name, secure)
                    dialog = null
                }
            },
            onDismiss = { dialog = null },
            onDelete = { dialog = DialogState.DeleteGroup(d.group) },
        )
        is DialogState.DeleteGroup -> ConfirmDeleteDialog(
            title = "Delete \"${d.group.name}\"?",
            message = "This deletes the tab and every note, image and voice memo in it. This can't be undone.",
            onConfirm = { viewModel.deleteGroup(d.group); dialog = null },
            onDismiss = { dialog = null },
        )
        DialogState.NewTextNote -> NoteEditorDialog(
            heading = "New note",
            initialTitle = "",
            initialText = "",
            textLabel = "Note",
            onSave = { title, text -> viewModel.addTextNote(title, text); dialog = null },
            onDismiss = { dialog = null },
        )
        is DialogState.EditNote -> NoteEditorDialog(
            heading = "Edit note",
            autoFocus = false,
            initialTitle = d.note.title,
            initialText = d.note.text,
            textLabel = if (d.note.type == NoteType.TEXT) "Note" else "Caption",
            onSave = { title, text ->
                viewModel.updateNote(d.note.copy(title = title.trim(), text = text.trim()))
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is DialogState.DeleteNote -> ConfirmDeleteDialog(
            title = "Delete note?",
            message = "This note will be permanently removed.",
            onConfirm = { viewModel.deleteNote(d.note); dialog = null },
            onDismiss = { dialog = null },
        )
        is DialogState.ViewImage -> ImageViewerDialog(
            model = rememberImageModel(d.note, viewModel::imageModel),
            onDismiss = { dialog = null },
        )
    }

    // A tab that locks while one of its dialogs is open (app sent to background) closes the dialog.
    LaunchedEffect(state.isLocked) {
        if (state.isLocked && dialog !is DialogState.AddGroup) dialog = null
    }
}

@Composable
private fun AddNoteFab(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onText: () -> Unit,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onVoice: () -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 45f else 0f, label = "fabRotation")

    fun pick(action: () -> Unit) {
        onExpandedChange(false)
        action()
    }

    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FabMenuItem("Voice memo", Icons.Default.Mic) { pick(onVoice) }
                FabMenuItem("Take photo", Icons.Default.CameraAlt) { pick(onCamera) }
                FabMenuItem("Image from gallery", Icons.Default.Image) { pick(onGallery) }
                FabMenuItem("Text note", Icons.AutoMirrored.Filled.Notes) { pick(onText) }
            }
        }
        FloatingActionButton(onClick = { onExpandedChange(!expanded) }) {
            Icon(
                Icons.Default.Add,
                contentDescription = if (expanded) "Close menu" else "Add note",
                modifier = Modifier.rotate(rotation),
            )
        }
    }
}

@Composable
private fun FabMenuItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            onClick = onClick,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        SmallFloatingActionButton(onClick = onClick, modifier = Modifier.padding(end = 4.dp)) {
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
private fun LockedGroup(groupName: String, onUnlock: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("$groupName is locked", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Use your fingerprint to see the notes in this tab.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) {
            Icon(Icons.Default.Fingerprint, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Unlock")
        }
    }
}

@Composable
private fun EmptyGroup(groupName: String, hiddenActionedCount: Int, onShowActioned: () -> Unit) {
    if (hiddenActionedCount > 0) {
        AllActioned(groupName, hiddenActionedCount, onShowActioned)
        return
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.StickyNote2,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (groupName.isBlank()) "No notes yet" else "No notes in $groupName yet",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Tap + to add a text note, an image or a voice memo.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Every note in the tab is ticked off and "Hide actioned notes" is on. */
@Composable
private fun AllActioned(groupName: String, hiddenCount: Int, onShowActioned: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(
            Icons.Default.TaskAlt,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (groupName.isBlank()) "All caught up" else "All caught up in $groupName",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (hiddenCount == 1) "1 actioned note is hidden." else "$hiddenCount actioned notes are hidden.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onShowActioned) { Text("Show actioned notes") }
    }
}
