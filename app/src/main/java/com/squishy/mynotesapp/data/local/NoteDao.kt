package com.squishy.mynotesapp.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    /** Open items first, then newest first. */
    @Query("SELECT * FROM notes WHERE groupId = :groupId ORDER BY isActioned ASC, createdAt DESC")
    fun observeNotes(groupId: Long): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE groupId = :groupId")
    suspend fun notesForGroup(groupId: Long): List<NoteEntity>

    @Query("SELECT mediaPath FROM notes WHERE groupId = :groupId AND mediaPath IS NOT NULL")
    suspend fun mediaPathsForGroup(groupId: Long): List<String>

    @Insert
    suspend fun insert(note: NoteEntity): Long

    @Update
    suspend fun update(note: NoteEntity)

    @Query("UPDATE notes SET isActioned = :actioned, updatedAt = :now WHERE id = :id")
    suspend fun setActioned(id: Long, actioned: Boolean, now: Long = System.currentTimeMillis()): Int

    @Query("UPDATE notes SET isActioned = :actioned, updatedAt = :now WHERE linkedTaskId = :taskId")
    suspend fun setActionedByTaskId(taskId: String, actioned: Boolean, now: Long = System.currentTimeMillis()): Int

    @Query("UPDATE notes SET linkedTaskId = :taskId WHERE id = :id")
    suspend fun setLinkedTask(id: Long, taskId: String)

    @Delete
    suspend fun delete(note: NoteEntity)
}
