package com.squishy.mynotesapp.integration

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.squishy.mynotesapp.data.NotesRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives "task completed / reopened" from the task app and ticks (or unticks) the linked note.
 * Protected in the manifest by [TaskAppContract.PERMISSION_UPDATE_NOTES].
 *
 * The note can be identified by [TaskAppContract.EXTRA_NOTE_ID] (preferred) or by the
 * [TaskAppContract.EXTRA_TASK_ID] the task app returned when the task was created.
 */
class TaskStatusReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun notesRepository(): NotesRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TaskAppContract.ACTION_SET_NOTE_ACTIONED) return
        val noteId = intent.getLongExtra(TaskAppContract.EXTRA_NOTE_ID, -1L)
        val taskId = intent.getStringExtra(TaskAppContract.EXTRA_TASK_ID)
        val actioned = intent.getBooleanExtra(TaskAppContract.EXTRA_ACTIONED, true)
        if (noteId < 0 && taskId.isNullOrBlank()) return

        val repository = EntryPointAccessors
            .fromApplication(context.applicationContext, ReceiverEntryPoint::class.java)
            .notesRepository()

        val pending = goAsync()
        scope.launch {
            try {
                val updated = if (noteId >= 0) {
                    repository.setActioned(noteId, actioned)
                } else {
                    repository.setActionedByTaskId(taskId!!, actioned)
                }
                Log.i(TAG, "Note ${if (noteId >= 0) noteId else "for task $taskId"} actioned=$actioned updated=$updated")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "TaskStatusReceiver"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
