package io.github.wzc666.esimkeeper.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.DeviceSimReader
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.RoomCardRepository
import io.github.wzc666.esimkeeper.data.RoomCheckinRepository
import io.github.wzc666.esimkeeper.data.RoomExpenseRepository
import io.github.wzc666.esimkeeper.data.SubscriptionSimReader
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): EsimDatabase =
        Room.databaseBuilder(ctx, EsimDatabase::class.java, "esim.db")
            .addMigrations(EsimDatabase.MIGRATION_4_5)
            .build()

    @Provides
    @Singleton
    fun provideSyncClient(prefs: io.github.wzc666.esimkeeper.data.sync.SyncPrefs): io.github.wzc666.esimkeeper.data.sync.SyncClient =
        io.github.wzc666.esimkeeper.data.sync.SyncClient(configProvider = { prefs.config() })

    @Provides
    @Singleton
    fun provideCardRepository(impl: RoomCardRepository): CardRepository = impl

    @Provides
    @Singleton
    fun provideCheckinRepository(impl: RoomCheckinRepository): CheckinRepository = impl

    @Provides
    @Singleton
    fun provideExpenseRepository(impl: RoomExpenseRepository): ExpenseRepository = impl

    @Provides
    @Singleton
    fun provideSimReader(impl: SubscriptionSimReader): DeviceSimReader = impl

    @Provides
    @Singleton
    fun provideSyncTrigger(
        @ApplicationContext ctx: Context,
        prefs: io.github.wzc666.esimkeeper.data.sync.SyncPrefs,
    ): io.github.wzc666.esimkeeper.data.sync.SyncTrigger =
        io.github.wzc666.esimkeeper.data.sync.WorkManagerSyncTrigger(
            configProvider = { prefs.config() },
            enqueue = { io.github.wzc666.esimkeeper.data.sync.SyncUploadWorker.enqueue(ctx) },
        )

    @Provides
    @Singleton
    fun provideBackupCloud(
        prefs: io.github.wzc666.esimkeeper.data.sync.SyncPrefs,
        sync: io.github.wzc666.esimkeeper.data.sync.SyncRepository,
        trigger: io.github.wzc666.esimkeeper.data.sync.SyncTrigger,
    ): io.github.wzc666.esimkeeper.data.sync.BackupCloud =
        io.github.wzc666.esimkeeper.data.sync.RepositoryBackupCloud(prefs, sync, trigger)

    @Provides
    @Singleton
    fun provideSyncGate(
        prefs: io.github.wzc666.esimkeeper.data.sync.SyncPrefs,
        sync: io.github.wzc666.esimkeeper.data.sync.SyncRepository,
    ): io.github.wzc666.esimkeeper.data.sync.SyncGate =
        io.github.wzc666.esimkeeper.data.sync.RepositorySyncGate(prefs, sync)
}
