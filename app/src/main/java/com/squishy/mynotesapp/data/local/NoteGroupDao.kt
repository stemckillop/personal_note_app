package com.squishy.mynotesapp.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteGroupDao {
    @Query("SELECT * FROM note_groups ORDER BY position ASC, id ASC")
    fun observeGroups(): Flow<List<NoteGroupEntity>>

    @Query("SELECT * FROM note_groups WHERE id = :id")
    suspend fun getById(id: Long): NoteGroupEntity?

    @Query("SELECT COUNT(*) FROM note_groups")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM note_groups")
    suspend fun maxPosition(): Int

    @Insert
    suspend fun insert(group: NoteGroupEntity): Long

    @Update
    suspend fun update(group: NoteGroupEntity)

    @Delete
    suspend fun delete(group: NoteGroupEntity)
}
