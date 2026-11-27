package com.squishy.mynotesapp.integration

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import com.squishy.mynotesapp.data.local.NoteEntity
import com.squishy.mynotesapp.data.local.NoteType

/**
 * The agreement between this app and a task app. See docs/TASK_APP_INTEGRATION.md.
 *
 * Notes -> Tasks: we start an activity with [ACTION_CREATE_TASK]; the task app creates a task and
 * returns RESULT_OK with [EXTRA_TASK_ID] (and echoes [EXTRA_NOTE_ID]).
 *
 * Tasks -> Notes: when that task is completed (or reopened) the task app sends an explicit broadcast
 * [ACTION_SET_NOTE_ACTIONED] to this package. It must hold [PERMISSION_UPDATE_NOTES], a signature
 * permission, so only apps signed with the same key as this one can do it.
 */
object TaskAppContract {
    const val NOTES_PACKAGE = "com.squishy.mynotesapp"

    const val ACTION_CREATE_TASK = "com.squishy.dailytracker.action.CREATE_ENTRY"
    const val ACTION_SET_NOTE_ACTIONED = "com.squishy.mynotesapp.action.SET_NOTE_ACTIONED"
    const val PERMISSION_UPDATE_NOTES = "com.squishy.mynotesapp.permission.UPDATE_NOTES"

    const val EXTRA_NOTE_ID = "com.squishy.mynotesapp.extra.NOTE_ID"
    const val EXTRA_TASK_ID = "com.squishy.mynotesapp.extra.TASK_ID"
    const val EXTRA_TITLE = "com.squishy.mynotesapp.extra.TITLE"
    const val EXTRA_TEXT = "com.squishy.mynotesapp.extra.TEXT"
    const val EXTRA_NOTE_TYPE = "com.squishy.mynotesapp.extra.NOTE_TYPE"
    const val EXTRA_ACTIONED = "com.squishy.mynotesapp.extra.ACTIONED"

    fun createTaskIntent(note: NoteEntity): Intent =
        Intent(ACTION_CREATE_TASK)
            .putExtra(EXTRA_NOTE_ID, note.id)
            .putExtra(EXTRA_TITLE, note.title.ifBlank { defaultTitle(note.type) })
            .putExtra(EXTRA_TEXT, note.text)
            .putExtra(EXTRA_NOTE_TYPE, note.type.name)

    /** Is a task app installed that understands [ACTION_CREATE_TASK]? */
    fun isTaskAppInstalled(context: Context): Boolean =
        Intent(ACTION_CREATE_TASK).resolveActivity(context.packageManager) != null

    /** Plain-text fallback when no task app is installed. */
    fun shareIntent(note: NoteEntity, chooserTitle: String = "Share note"): Intent {
        val body = listOf(note.title.ifBlank { defaultTitle(note.type) }, note.text)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        return Intent.createChooser(send, chooserTitle)
    }

    private fun defaultTitle(type: NoteType) = when (type) {
        NoteType.TEXT -> "Untitled note"
        NoteType.IMAGE -> "Image note"
        NoteType.VOICE -> "Voice memo"
    }
}

data class TaskCreated(val noteId: Long, val taskId: String?)

/** Launches the task app and reads back the id of the task it created. */
class CreateTaskFromNote : ActivityResultContract<NoteEntity, TaskCreated?>() {
    private var lastNoteId: Long = -1

    override fun createIntent(context: Context, input: NoteEntity): Intent {
        lastNoteId = input.id
        return TaskAppContract.createTaskIntent(input)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): TaskCreated? {
        if (resultCode != Activity.RESULT_OK) return null
        val noteId = intent?.getLongExtra(TaskAppContract.EXTRA_NOTE_ID, -1L)?.takeIf { it >= 0 } ?: lastNoteId
        if (noteId < 0) return null
        return TaskCreated(noteId, intent?.getStringExtra(TaskAppContract.EXTRA_TASK_ID)?.takeIf { it.isNotBlank() })
    }
}
