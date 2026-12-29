package com.singstudio.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.singstudio.app.data.local.db.MediaDao
import com.singstudio.app.data.local.db.PlaylistDao
import com.singstudio.app.data.local.db.RecordingDao
import com.singstudio.app.data.local.db.SingStudioDatabase
import com.singstudio.app.data.repository.MediaRepositoryImpl
import com.singstudio.app.data.repository.RecordingRepositoryImpl
import com.singstudio.app.data.repository.SettingsRepositoryImpl
import com.singstudio.app.domain.analysis.NoOpPitchDetector
import com.singstudio.app.domain.analysis.PitchDetector
import com.singstudio.app.domain.repository.MediaRepository
import com.singstudio.app.domain.repository.RecordingRepository
import com.singstudio.app.domain.repository.SettingsRepository
import dagger.Binds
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
    fun provideDatabase(@ApplicationContext context: Context): SingStudioDatabase =
        Room.databaseBuilder(
            context,
            SingStudioDatabase::class.java,
            "sing_studio.db"
        ).fallbackToDestructiveMigration().build()

    @Provides
    fun provideMediaDao(db: SingStudioDatabase): MediaDao = db.mediaDao()

    @Provides
    fun providePlaylistDao(db: SingStudioDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideRecordingDao(db: SingStudioDatabase): RecordingDao = db.recordingDao()
}

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        produceFile = { context.preferencesDataStoreFile("sing_studio_settings") }
    )
}

@Module
@InstallIn(SingletonComponent::class)
object AnalysisModule {

    @Provides
    @Singleton
    fun providePitchDetector(): PitchDetector = NoOpPitchDetector()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindMediaRepository(impl: MediaRepositoryImpl): MediaRepository

    @Binds
    @Singleton
    abstract fun bindRecordingRepository(impl: RecordingRepositoryImpl): RecordingRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}
