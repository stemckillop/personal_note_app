# Connecting 0 Note left behind to your task app

This guide covers what to add to **your task app** so that:

1. **Note → task:** In 0 Note left behind, long-press a note and pick **Send to task app**. Your task app opens with the note's title and text and creates a task from it.
2. **Task → note:** When you complete that task in your task app, the note gets ticked off as **actioned** in 0 Note left behind. Reopening the task unticks it.

The notes side is already built. All the steps below go in the task app.

```
 0 Note left behind                              Your task app
 ───────────────────                             ─────────────
 "Send to task app"  ── startActivityForResult ─▶ CreateTaskFromNoteActivity
                         action CREATE_ENTRY        creates task, stores noteId
 note shows            ◀── RESULT_OK ──────────── returns TASK_ID
 "In task app"

 TaskStatusReceiver   ◀── explicit broadcast ──── user completes the task
 ticks the note           SET_NOTE_ACTIONED         (needs UPDATE_NOTES permission)
```

---

## The contract

All names are defined in `app/src/main/java/com/squishy/mynotesapp/integration/TaskAppContract.kt`. Copy these constants into your task app.

| Name | Value | Direction |
|---|---|---|
| Action: create task | `com.squishy.dailytracker.action.CREATE_ENTRY` | notes → tasks (activity) |
| Action: set actioned | `com.squishy.mynotesapp.action.SET_NOTE_ACTIONED` | tasks → notes (broadcast) |
| Permission | `com.squishy.mynotesapp.permission.UPDATE_NOTES` | the task app must hold it |
| Notes package | `com.squishy.mynotesapp` | |
| `…extra.NOTE_ID` | `Long`: the note's id | both ways |
| `…extra.TITLE` | `String`: the note title (never blank) | notes → tasks |
| `…extra.TEXT` | `String`: the body or caption (may be empty) | notes → tasks |
| `…extra.NOTE_TYPE` | `"TEXT"`, `"IMAGE"` or `"VOICE"` | notes → tasks |
| `…extra.TASK_ID` | `String`: your task's id | tasks → notes |
| `…extra.ACTIONED` | `Boolean`: `true` = done, `false` = reopened | tasks → notes |

Every extra key is prefixed with `com.squishy.mynotesapp.extra.`.

---

## Step 1: Sign both apps with the same key

`UPDATE_NOTES` is a **signature** permission. Android only grants it to apps signed with the same certificate as 0 Note left behind. This stops any other app on the phone from ticking your notes off.

- **Debug builds** from this Mac already share `~/.android/debug.keystore`, so they match automatically.
- **Release builds** must be signed with the same upload/release keystore. If you use Play App Signing, both apps must be signed by the same app signing key.

## Step 2: Task app `AndroidManifest.xml`

```xml
<manifest ...>

    <!-- Allowed to tick notes off (granted automatically when the signing keys match). -->
    <uses-permission android:name="com.squishy.mynotesapp.permission.UPDATE_NOTES" />

    <!-- Android 11+: lets the task app see and message the notes app. -->
    <queries>
        <package android:name="com.squishy.mynotesapp" />
    </queries>

    <application ...>

        <!-- Opened by "Send to task app" in 0 Note left behind. -->
        <activity
            android:name=".integration.CreateTaskFromNoteActivity"
            android:exported="true"
            android:excludeFromRecents="true"
            android:theme="@android:style/Theme.Translucent.NoTitleBar">
            <intent-filter>
                <action android:name="com.squishy.dailytracker.action.CREATE_ENTRY" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>

    </application>
</manifest>
```

The `DEFAULT` category is required: without it Android won't deliver the intent, and the notes app falls back to the share sheet.

## Step 3: Store the note id on your task

Add a nullable column to your task entity so you know which note to tick off later:

```kotlin
@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val isDone: Boolean = false,
    /** Id of the note in 0 Note left behind this task came from, if any. */
    val linkedNoteId: Long? = null,
)
```

If the task app already ships a Room database, bump its version and add a migration (or an `AutoMigration`) for the new column.

## Step 4: Receive the note and create the task

This activity creates the task straight away and closes, so the user goes right back to their notes. If you'd rather let the user edit the task first, show your normal "new task" screen and call `setResult` and `finish` when they save.

```kotlin
package com.yourname.tasks.integration

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class CreateTaskFromNoteActivity : ComponentActivity() {

    @Inject lateinit var tasks: TaskRepository // your own repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // already handled before a config change

        val noteId = intent.getLongExtra(NotesApp.EXTRA_NOTE_ID, -1L)
        val title = intent.getStringExtra(NotesApp.EXTRA_TITLE).orEmpty()
        val text = intent.getStringExtra(NotesApp.EXTRA_TEXT).orEmpty()
        if (intent.action != NotesApp.ACTION_CREATE_TASK || noteId < 0 || title.isBlank()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        lifecycleScope.launch {
            val taskId = tasks.addTask(title = title, notes = text, linkedNoteId = noteId)
            Toast.makeText(this@CreateTaskFromNoteActivity, "Task added", Toast.LENGTH_SHORT).show()
            setResult(
                Activity.RESULT_OK,
                Intent()
                    .putExtra(NotesApp.EXTRA_NOTE_ID, noteId)
                    .putExtra(NotesApp.EXTRA_TASK_ID, taskId.toString()),
            )
            finish()
        }
    }
}
```

## Step 5: Tell the notes app when a task is completed

Put the contract and a helper in one place in the task app:

```kotlin
package com.yourname.tasks.integration

import android.content.Context
import android.content.Intent

object NotesApp {
    const val PACKAGE = "com.squishy.mynotesapp"
    const val ACTION_CREATE_TASK = "com.squishy.dailytracker.action.CREATE_ENTRY"
    const val ACTION_SET_NOTE_ACTIONED = "com.squishy.mynotesapp.action.SET_NOTE_ACTIONED"
    const val PERMISSION_UPDATE_NOTES = "com.squishy.mynotesapp.permission.UPDATE_NOTES"

    const val EXTRA_NOTE_ID = "com.squishy.mynotesapp.extra.NOTE_ID"
    const val EXTRA_TASK_ID = "com.squishy.mynotesapp.extra.TASK_ID"
    const val EXTRA_TITLE = "com.squishy.mynotesapp.extra.TITLE"
    const val EXTRA_TEXT = "com.squishy.mynotesapp.extra.TEXT"
    const val EXTRA_NOTE_TYPE = "com.squishy.mynotesapp.extra.NOTE_TYPE"
    const val EXTRA_ACTIONED = "com.squishy.mynotesapp.extra.ACTIONED"

    /** Ticks (or unticks) the linked note. Safe to call even if the notes app isn't installed. */
    fun setNoteActioned(context: Context, noteId: Long, actioned: Boolean) {
        val intent = Intent(ACTION_SET_NOTE_ACTIONED)
            .setPackage(PACKAGE) // explicit: background apps can't receive implicit broadcasts
            .putExtra(EXTRA_NOTE_ID, noteId)
            .putExtra(EXTRA_ACTIONED, actioned)
        context.sendBroadcast(intent)
    }
}
```

Then call it wherever a task's done state changes, for example in your repository:

```kotlin
suspend fun setDone(task: TaskEntity, done: Boolean) {
    taskDao.update(task.copy(isDone = done))
    task.linkedNoteId?.let { NotesApp.setNoteActioned(appContext, it, done) }
}
```

If you'd rather not store the note id, you can send `EXTRA_TASK_ID` (the id you returned in Step 4) instead of `EXTRA_NOTE_ID`. The notes app finds the note by the task id it saved.

---

## Testing it

1. Install **0 Note left behind first**, then the task app (see the troubleshooting section below for why).
2. Check that the permission was granted to the task app:
   ```bash
   adb shell dumpsys package com.yourname.tasks | grep UPDATE_NOTES
   ```
   You should see `com.squishy.mynotesapp.permission.UPDATE_NOTES: granted=true`.
3. In the notes app, long-press a note, tap **Send to task app**, and check that the task appears. The note card should now show **In task app**.
4. Complete the task in the task app, then go back to the notes app. The note should be ticked and moved below the open notes.
5. To watch it happen:
   ```bash
   adb logcat -s TaskStatusReceiver
   ```

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| "Send to task app" opens the share sheet instead | The task app's activity is missing the intent filter, the `DEFAULT` category, or `exported="true"`, or the task app isn't installed. |
| Task is created but completing it doesn't tick the note | The permission wasn't granted. Either the apps are signed with different keys, or the task app was installed **before** the notes app (Android only grants a custom permission if it already exists when the requesting app is installed). Uninstall and reinstall the task app. |
| Logcat shows `Permission Denial … requires com.squishy.mynotesapp.permission.UPDATE_NOTES` | Same as the row above. |
| Note doesn't change but there's no error | Check the note id is right. The notes app logs `updated=false` when no note matches. |

## Privacy and security notes

- **Locked tabs:** sending a note from a locked (fingerprint) tab copies its title and text into the task app in plain form. The task app doesn't encrypt it, so only send notes from locked tabs if you're happy for that text to live in the task app.
- **Images and voice memos:** only the note's title and caption are sent, not the media itself.
- **Permission scope:** the broadcast can only set the actioned tick. It can't read, change or delete note content.

## Possible next steps

- **Task → note:** add the opposite flow, where a task creates a note in a chosen tab, using the same pattern with an activity in the notes app.
- **Open the note from the task:** a deep link (for example `notesleftbehind://note/{id}`) that the task app can open from the task screen.
- **Two-way ticking:** when you tick a note, also complete the linked task, by mirroring Step 5 in the other direction.
