package com.squishy.mynotesapp.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [NoteGroupEntity::class, NoteEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // v2: secure tabs, per-note encryption flag, task app link.
        AutoMigration(from = 1, to = 2),
    ],
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun noteGroupDao(): NoteGroupDao
    abstract fun noteDao(): NoteDao
}
