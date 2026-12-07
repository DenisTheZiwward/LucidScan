package ro.denis.scanner.processing.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ro.denis.scanner.processing.crop.OpenCvPageCropProcessor
import ro.denis.scanner.processing.crop.PageCropProcessor
import ro.denis.scanner.processing.filters.DocumentFilterEngine
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.processing.ocr.OcrEngineRouter
import ro.denis.scanner.processing.ocr.PageOcrEngine
import ro.denis.scanner.processing.pdf.AndroidPdfPageThumbnailLoader
import ro.denis.scanner.processing.pdf.PdfGenerator
import ro.denis.scanner.processing.pdf.PdfGeneratorImpl
import ro.denis.scanner.processing.pdf.PdfMerger
import ro.denis.scanner.processing.pdf.PdfMergerImpl
import ro.denis.scanner.processing.pdf.PdfPageThumbnailLoader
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

    @Binds
    @Singleton
    abstract fun bindPdfGenerator(
        impl: PdfGeneratorImpl,
    ): PdfGenerator

    @Binds
    @Singleton
    abstract fun bindPdfMerger(
        impl: PdfMergerImpl,
    ): PdfMerger

    @Binds
    abstract fun bindPdfPageThumbnailLoader(
        impl: AndroidPdfPageThumbnailLoader,
    ): PdfPageThumbnailLoader

    @Binds
    @Singleton
    abstract fun bindPageOcrEngine(
        impl: OcrEngineRouter,
    ): PageOcrEngine

    @Binds
    @Singleton
    abstract fun bindPageCropProcessor(
        impl: OpenCvPageCropProcessor,
    ): PageCropProcessor
}
