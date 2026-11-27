package com.squishy.mynotesapp.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A tab at the top of the screen. */
@Entity(tableName = "note_groups")
data class NoteGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    val createdAt: Long = System.currentTimeMillis(),
    /** Locked behind biometrics; its notes and media are encrypted at rest. */
    @ColumnInfo(defaultValue = "0") val isSecure: Boolean = false,
)

enum class NoteType { TEXT, IMAGE, VOICE }

/** A single card inside a group. */
@Entity(
    tableName = "notes",
    foreignKeys = [
        ForeignKey(
            entity = NoteGroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("groupId"), Index("linkedTaskId")],
)
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val type: NoteType,
    val title: String = "",
    /** Body for text notes, optional caption for image / voice notes. */
    val text: String = "",
    /** Absolute path of the image or audio file in app storage. */
    val mediaPath: String? = null,
    /** Length of a voice memo in milliseconds. */
    val durationMs: Long = 0,
    val isActioned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /**
     * True when [title], [text] and the file at [mediaPath] are stored encrypted.
     * Tracked per note so a tab can be converted note-by-note safely.
     */
    @ColumnInfo(defaultValue = "0") val isEncrypted: Boolean = false,
    /** Id the task app gave back when this note was sent to it. */
    val linkedTaskId: String? = null,
)
