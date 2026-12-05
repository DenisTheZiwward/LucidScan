package ro.denis.scanner.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ro.denis.scanner.data.repository.DocumentRepositoryImpl
import ro.denis.scanner.data.storage.PdfExportStorage
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import javax.inject.Singleton

/** Hilt bindings for repository interfaces. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindDocumentRepository(
        impl: DocumentRepositoryImpl,
    ): DocumentRepository

    @Binds
    @Singleton
    abstract fun bindPdfExportDestination(
        impl: PdfExportStorage,
    ): PdfExportDestination
}
