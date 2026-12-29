package com.singstudio.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        PlaylistEntity::class,
        PlaylistMediaCrossRef::class,
        RecordingEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SingStudioDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun recordingDao(): RecordingDao
}
