package com.squishy.mynotesapp.data

import android.net.Uri
import com.squishy.mynotesapp.data.local.NoteDao
import com.squishy.mynotesapp.data.local.NoteEntity
import com.squishy.mynotesapp.data.local.NoteGroupDao
import com.squishy.mynotesapp.data.local.NoteGroupEntity
import com.squishy.mynotesapp.data.local.NoteType
import com.squishy.mynotesapp.data.media.MediaStorage
import com.squishy.mynotesapp.data.security.CryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single entry point for notes data. Callers always see plaintext notes; anything in a secure
 * tab is encrypted on the way in and decrypted on the way out.
 */
@Singleton
class NotesRepository @Inject constructor(
    private val groupDao: NoteGroupDao,
    private val noteDao: NoteDao,
    private val media: MediaStorage,
    private val crypto: CryptoManager,
) {
    fun observeGroups(): Flow<List<NoteGroupEntity>> = groupDao.observeGroups()

    /** Notes for a group with titles / captions decrypted. Media files stay encrypted on disk. */
    fun observeNotes(groupId: Long): Flow<List<NoteEntity>> =
        noteDao.observeNotes(groupId)
            .map { notes -> notes.map(::decrypted) }
            .flowOn(Dispatchers.Default)

    /** Makes sure there is always at least one tab to put notes in. */
    suspend fun ensureDefaultGroup() {
        if (groupDao.count() == 0) addGroup("General", secure = false)
    }

    // region Groups

    suspend fun addGroup(name: String, secure: Boolean): Long =
        groupDao.insert(
            NoteGroupEntity(name = name.trim(), position = groupDao.maxPosition() + 1, isSecure = secure),
        )

    /** Renames a group and, if [secure] changed, encrypts or decrypts everything in it. */
    suspend fun updateGroup(group: NoteGroupEntity, name: String, secure: Boolean) {
        groupDao.update(group.copy(name = name.trim(), isSecure = secure))
        if (secure != group.isSecure) convertNotes(group.id, encrypt = secure)
    }

    /**
     * Converts each note one at a time. The group flag is flipped first so new notes go in the right
     * form, and each note records whether it is encrypted, so an interrupted run is still readable
     * and simply picks up where it left off next time the setting is saved.
     */
    private suspend fun convertNotes(groupId: Long, encrypt: Boolean) {
        noteDao.notesForGroup(groupId)
            .filter { it.isEncrypted != encrypt }
            .forEach { note ->
                // A note that can't be decrypted is left untouched rather than overwritten.
                runCatching {
                    val plain = decryptFields(note)
                    val oldPath = note.mediaPath
                    val newPath = oldPath?.let {
                        if (encrypt) media.encryptFile(it, deleteSource = false) else media.decryptFile(it, deleteSource = false)
                    }
                    noteDao.update(
                        plain.copy(
                            title = if (encrypt) crypto.encryptString(plain.title) else plain.title,
                            text = if (encrypt) crypto.encryptString(plain.text) else plain.text,
                            mediaPath = newPath,
                            isEncrypted = encrypt,
                        ),
                    )
                    // Only remove the old file once the database points at the new one.
                    if (oldPath != newPath) media.delete(oldPath)
                }
            }
    }

    /** Deletes the group, its notes (via FK cascade) and every media file they used. */
    suspend fun deleteGroup(group: NoteGroupEntity) {
        val paths = noteDao.mediaPathsForGroup(group.id)
        groupDao.delete(group)
        paths.forEach { media.delete(it) }
    }

    private suspend fun isSecure(groupId: Long) = groupDao.getById(groupId)?.isSecure == true

    // endregion

    // region Notes

    suspend fun addTextNote(groupId: Long, title: String, text: String) =
        insert(NoteEntity(groupId = groupId, type = NoteType.TEXT, title = title, text = text))

    /** Imports a picked image (encrypting it straight away for secure tabs). */
    suspend fun addImageNote(groupId: Long, source: Uri) {
        val path = media.importImage(source, encrypt = isSecure(groupId))
        insert(NoteEntity(groupId = groupId, type = NoteType.IMAGE, mediaPath = path))
    }

    /** Adds an image/voice file already in app storage (camera, recorder), encrypting it if needed. */
    suspend fun addMediaNote(groupId: Long, type: NoteType, path: String, durationMs: Long = 0) {
        val finalPath = if (isSecure(groupId)) media.encryptFile(path) else path
        insert(NoteEntity(groupId = groupId, type = type, mediaPath = finalPath, durationMs = durationMs))
    }

    /** [note] is the plaintext form the UI holds; it is re-encrypted if the note is stored encrypted. */
    suspend fun updateNote(note: NoteEntity) {
        noteDao.update(encryptedIfNeeded(note).copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun setActioned(noteId: Long, actioned: Boolean): Boolean =
        noteDao.setActioned(noteId, actioned) > 0

    suspend fun setActionedByTaskId(taskId: String, actioned: Boolean): Boolean =
        noteDao.setActionedByTaskId(taskId, actioned) > 0

    suspend fun linkTask(noteId: Long, taskId: String) = noteDao.setLinkedTask(noteId, taskId)

    suspend fun deleteNote(note: NoteEntity) {
        noteDao.delete(note)
        media.delete(note.mediaPath)
    }

    suspend fun readDecryptedMedia(path: String): ByteArray = media.readDecrypted(path)

    private suspend fun insert(note: NoteEntity): Long {
        val secure = isSecure(note.groupId)
        return noteDao.insert(encryptedIfNeeded(note.copy(isEncrypted = secure)))
    }

    private fun encryptedIfNeeded(note: NoteEntity): NoteEntity =
        if (!note.isEncrypted) {
            note
        } else {
            note.copy(title = crypto.encryptString(note.title), text = crypto.encryptString(note.text))
        }

    private fun decryptFields(note: NoteEntity): NoteEntity =
        if (!note.isEncrypted) {
            note
        } else {
            note.copy(title = crypto.decryptString(note.title), text = crypto.decryptString(note.text))
        }

    private fun decrypted(note: NoteEntity): NoteEntity =
        runCatching { decryptFields(note) }.getOrElse {
            // Key missing (e.g. data restored onto another phone) – show something instead of crashing.
            note.copy(title = "Can't decrypt this note", text = "")
        }

    // endregion
}
