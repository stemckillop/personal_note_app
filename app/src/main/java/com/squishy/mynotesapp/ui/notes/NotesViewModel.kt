package com.squishy.mynotesapp.ui.notes

import android.net.Uri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.squishy.mynotesapp.data.NotesRepository
import com.squishy.mynotesapp.data.local.NoteEntity
import com.squishy.mynotesapp.data.local.NoteGroupEntity
import com.squishy.mynotesapp.data.local.NoteType
import com.squishy.mynotesapp.data.media.AudioPlayer
import com.squishy.mynotesapp.data.media.AudioRecorder
import com.squishy.mynotesapp.data.media.MediaStorage
import com.squishy.mynotesapp.data.media.PlaybackState
import com.squishy.mynotesapp.data.settings.NoteLayout
import com.squishy.mynotesapp.data.settings.SettingsRepository
import com.squishy.mynotesapp.integration.TaskCreated
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class NotesUiState(
    val groups: List<NoteGroupEntity> = emptyList(),
    val selectedGroupId: Long? = null,
    val notes: List<NoteEntity> = emptyList(),
    val unlockedGroupIds: Set<Long> = emptySet(),
    val layout: NoteLayout = NoteLayout.GRID,
    val hideActioned: Boolean = false,
    /** How many actioned notes in this tab are hidden by [hideActioned]. */
    val hiddenActionedCount: Int = 0,
    val isLoading: Boolean = true,
) {
    val selectedIndex: Int get() = groups.indexOfFirst { it.id == selectedGroupId }.coerceAtLeast(0)
    val selectedGroup: NoteGroupEntity? get() = groups.getOrNull(selectedIndex)

    /** The selected tab is secure and hasn't been unlocked yet. */
    val isLocked: Boolean get() = selectedGroup?.let { !isUnlocked(it) } ?: false

    fun isUnlocked(group: NoteGroupEntity) = !group.isSecure || group.id in unlockedGroupIds
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotesViewModel @Inject constructor(
    private val repository: NotesRepository,
    private val media: MediaStorage,
    private val recorder: AudioRecorder,
    private val player: AudioPlayer,
    private val settings: SettingsRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val requestedGroupId = savedState.getStateFlow<Long?>(KEY_GROUP, null)

    /** Secure tabs unlocked in this session. Deliberately not saved: they re-lock when the app leaves the screen. */
    private val unlockedGroupIds = MutableStateFlow<Set<Long>>(emptySet())

    private val groups = repository.observeGroups()

    val uiState: StateFlow<NotesUiState> =
        combine(
            groups,
            requestedGroupId,
            unlockedGroupIds,
            settings.noteLayout,
            settings.hideActioned,
        ) { list, requested, unlocked, layout, hideActioned ->
            val selected = list.firstOrNull { it.id == requested } ?: list.firstOrNull()
            NotesUiState(
                groups = list,
                selectedGroupId = selected?.id,
                unlockedGroupIds = unlocked,
                layout = layout,
                hideActioned = hideActioned,
                isLoading = false,
            )
        }.flatMapLatest { base ->
            val id = base.selectedGroupId
            // Locked tabs never even read (or decrypt) their notes.
            if (id == null || base.isLocked) {
                flowOf(base)
            } else {
                repository.observeNotes(id).map { notes ->
                    if (base.hideActioned) {
                        val visible = notes.filterNot { it.isActioned }
                        base.copy(notes = visible, hiddenActionedCount = notes.size - visible.size)
                    } else {
                        base.copy(notes = notes)
                    }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotesUiState())

    val playback: StateFlow<PlaybackState> = player.state

    /** Non-null while recording: the wall-clock time the recording started at. */
    private val _recordingStartedAt = MutableStateFlow<Long?>(null)
    val recordingStartedAt: StateFlow<Long?> = _recordingStartedAt.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    // region Auto-lock

    /**
     * Set just before we open the camera, photo picker or task app ourselves, so that the trip out
     * of the app doesn't lock the tab the user is working in.
     */
    private var keepUnlockedForExternalActivity = false

    private val processObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            if (keepUnlockedForExternalActivity) {
                keepUnlockedForExternalActivity = false
            } else {
                lockAllSecureGroups()
            }
        }
    }

    init {
        viewModelScope.launch { repository.ensureDefaultGroup() }
        ProcessLifecycleOwner.get().lifecycle.addObserver(processObserver)
    }

    fun beforeExternalActivity() {
        keepUnlockedForExternalActivity = true
    }

    private fun afterExternalActivity() {
        keepUnlockedForExternalActivity = false
    }

    fun lockAllSecureGroups() {
        if (unlockedGroupIds.value.isEmpty()) return
        player.stop()
        unlockedGroupIds.value = emptySet()
    }

    // endregion

    private fun currentGroupId(): Long? = uiState.value.selectedGroupId

    fun setLayout(layout: NoteLayout) {
        viewModelScope.launch { settings.setNoteLayout(layout) }
    }

    fun setHideActioned(hide: Boolean) {
        viewModelScope.launch { settings.setHideActioned(hide) }
    }

    // region Groups / tabs

    fun selectGroup(id: Long) {
        savedState[KEY_GROUP] = id
    }

    /** Call only after the biometric prompt succeeded. */
    fun unlockGroup(id: Long) {
        unlockedGroupIds.update { it + id }
    }

    /** For secure tabs the caller must have authenticated first. */
    fun addGroup(name: String, secure: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.addGroup(name, secure)
            if (secure) unlockGroup(id)
            selectGroup(id)
        }
    }

    /** If [secure] changes, the caller must have authenticated first. */
    fun updateGroup(group: NoteGroupEntity, name: String, secure: Boolean) {
        if (name.isBlank()) return
        viewModelScope.launch {
            if (secure) unlockGroup(group.id)
            runCatching { repository.updateGroup(group, name, secure) }
                .onFailure { _messages.send("Couldn't update the tab") }
                .onSuccess {
                    when {
                        secure && !group.isSecure -> _messages.send("Tab locked. Its notes are now encrypted.")
                        !secure && group.isSecure -> _messages.send("Lock removed. Notes in this tab are no longer encrypted.")
                    }
                }
        }
    }

    fun deleteGroup(group: NoteGroupEntity) {
        viewModelScope.launch {
            player.stop()
            repository.deleteGroup(group)
            unlockedGroupIds.update { it - group.id }
            repository.ensureDefaultGroup()
        }
    }

    // endregion

    // region Notes

    fun addTextNote(title: String, body: String) {
        val groupId = currentGroupId() ?: return
        if (title.isBlank() && body.isBlank()) return
        viewModelScope.launch { repository.addTextNote(groupId, title.trim(), body.trim()) }
    }

    fun updateNote(note: NoteEntity) {
        viewModelScope.launch { repository.updateNote(note) }
    }

    fun setActioned(note: NoteEntity, actioned: Boolean) {
        viewModelScope.launch { repository.setActioned(note.id, actioned) }
    }

    fun deleteNote(note: NoteEntity) {
        player.stopIfPlaying(note.id)
        viewModelScope.launch { repository.deleteNote(note) }
    }

    /** What to hand Coil for an image note: the file itself, or decrypted bytes held only in memory. */
    suspend fun imageModel(note: NoteEntity): Any? {
        val path = note.mediaPath ?: return null
        return if (note.isEncrypted) runCatching { repository.readDecryptedMedia(path) }.getOrNull() else File(path)
    }

    // endregion

    // region Images

    fun onImagePicked(uri: Uri?) {
        afterExternalActivity()
        val groupId = currentGroupId() ?: return
        if (uri == null) return
        viewModelScope.launch {
            runCatching { repository.addImageNote(groupId, uri) }
                .onFailure { _messages.send("Couldn't add that image") }
        }
    }

    /** Creates the file the camera will write to and returns the URI to hand to the camera app. */
    fun prepareCameraCapture(): Uri {
        beforeExternalActivity()
        val (file, uri) = media.newCameraTarget()
        savedState[KEY_PENDING_PHOTO] = file.absolutePath
        return uri
    }

    fun onCameraResult(success: Boolean) {
        afterExternalActivity()
        val path = savedState.get<String>(KEY_PENDING_PHOTO) ?: return
        savedState[KEY_PENDING_PHOTO] = null
        val groupId = currentGroupId()
        viewModelScope.launch {
            if (success && groupId != null && File(path).length() > 0) {
                repository.addMediaNote(groupId, NoteType.IMAGE, path)
            } else {
                media.delete(path)
            }
        }
    }

    // endregion

    // region Voice memos

    fun startRecording() {
        if (recorder.isRecording) return
        player.stop()
        runCatching { recorder.start(media.newAudioFile()) }
            .onSuccess { _recordingStartedAt.value = System.currentTimeMillis() }
            .onFailure { viewModelScope.launch { _messages.send("Couldn't start recording") } }
    }

    fun stopRecording(save: Boolean) {
        _recordingStartedAt.value = null
        if (!save) {
            recorder.stopAndDiscard()
            return
        }
        val recording = recorder.stop()
        val groupId = currentGroupId()
        viewModelScope.launch {
            if (recording == null || groupId == null) {
                recording?.file?.delete()
                _messages.send("Recording was too short")
            } else {
                repository.addMediaNote(groupId, NoteType.VOICE, recording.file.absolutePath, recording.durationMs)
            }
        }
    }

    fun togglePlayback(note: NoteEntity) {
        val path = note.mediaPath ?: return
        player.toggle(note.id, path, note.isEncrypted)
    }

    // endregion

    // region Task app

    fun onTaskAppResult(result: TaskCreated?) {
        afterExternalActivity()
        if (result == null) return
        viewModelScope.launch {
            result.taskId?.let { repository.linkTask(result.noteId, it) }
            _messages.send("Sent to your task app")
        }
    }

    fun onShareSheetClosed() = afterExternalActivity()

    // endregion

    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(processObserver)
        recorder.stopAndDiscard()
        player.stop()
    }

    private companion object {
        const val KEY_GROUP = "selected_group"
        const val KEY_PENDING_PHOTO = "pending_photo"
    }
}
