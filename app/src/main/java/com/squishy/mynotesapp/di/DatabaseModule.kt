package com.squishy.mynotesapp.di

import android.content.Context
import androidx.room.Room
import com.squishy.mynotesapp.data.local.NoteDao
import com.squishy.mynotesapp.data.local.NoteGroupDao
import com.squishy.mynotesapp.data.local.NotesDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NotesDatabase =
        Room.databaseBuilder(context, NotesDatabase::class.java, "notes.db").build()

    @Provides
    fun provideNoteGroupDao(db: NotesDatabase): NoteGroupDao = db.noteGroupDao()

    @Provides
    fun provideNoteDao(db: NotesDatabase): NoteDao = db.noteDao()
}
