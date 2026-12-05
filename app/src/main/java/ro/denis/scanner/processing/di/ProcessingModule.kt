package ro.denis.scanner.processing.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ro.denis.scanner.processing.filters.DocumentFilterEngine
import ro.denis.scanner.processing.filters.PageFilterProcessor
import javax.inject.Singleton

/** Hilt bindings for image processing, PDF, and OCR pipelines. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ProcessingModule {
    @Binds
    @Singleton
    abstract fun bindPageFilterProcessor(
        impl: DocumentFilterEngine,
    ): PageFilterProcessor
}
