package ro.denis.scanner.data.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ro.denis.scanner.data.local.ScannerDatabase
import ro.denis.scanner.data.local.dao.DocumentDao
import javax.inject.Singleton

/** Hilt module providing the Room database and DAOs. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideScannerDatabase(
        @ApplicationContext context: Context,
    ): ScannerDatabase = Room.databaseBuilder(
        context,
        ScannerDatabase::class.java,
        "scanner.db",
    ).build()

    @Provides
    fun provideDocumentDao(database: ScannerDatabase): DocumentDao = database.documentDao()
}
