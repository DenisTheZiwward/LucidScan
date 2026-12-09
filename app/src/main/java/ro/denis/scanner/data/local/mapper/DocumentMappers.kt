package ro.denis.scanner.data.local.mapper

import ro.denis.scanner.data.local.entity.DocumentEntity
import ro.denis.scanner.data.local.entity.PageEntity
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page

internal fun DocumentEntity.toDomain(): Document = Document(
    id = id,
    name = name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pageCount = pageCount,
    pdfUri = pdfUri,
    thumbnailPath = thumbnailPath,
)

internal fun PageEntity.toDomain(): Page = Page(
    id = id,
    documentId = documentId,
    position = position,
    originalPath = originalPath,
    processedPath = processedPath,
    filter = FilterType.fromName(filter),
    rotation = rotation,
    ocrText = ocrText,
    croppedPath = croppedPath,
    filterIntensity = filterIntensity,
    sourceDpi = sourceDpi,
)

internal fun Page.toEntity(): PageEntity = PageEntity(
    id = id,
    documentId = documentId,
    position = position,
    originalPath = originalPath,
    processedPath = processedPath,
    filter = filter.name,
    filterIntensity = filterIntensity,
    rotation = rotation,
    ocrText = ocrText,
    croppedPath = croppedPath,
    sourceDpi = sourceDpi,
)
