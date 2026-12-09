package ro.denis.scanner.ui.pdfviewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums

/** Route composable connecting [PdfViewerViewModel] to [PdfViewerScreen]. */
@Composable
fun PdfViewerRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PdfViewerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    PdfViewerScreen(
        uiState = uiState,
        loadPageBitmap = viewModel::loadPageBitmap,
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * Simple read-only in-app PDF previewer backed by `PdfRenderer` with vertical page scrolling,
 * pinch-to-zoom, and double-tap zoom.
 */
@Composable
fun PdfViewerScreen(
    uiState: PdfViewerUiState,
    loadPageBitmap: suspend (pageIndex: Int) -> Bitmap?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            GlassTopBar(
                title = uiState.title.ifBlank { stringResource(R.string.pdf_viewer_title) },
                navigationIcon = {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.editor_back),
                        onClick = onBack,
                        size = 40.dp,
                    )
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .hazeSource(state = hazeState, zIndex = 1f)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                            zoomScale = nextScale
                            panOffset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                val maxOffset = 700f * (nextScale - 1f)
                                Offset(
                                    x = (panOffset.x + pan.x).coerceIn(-maxOffset, maxOffset),
                                    y = (panOffset.y + pan.y).coerceIn(-maxOffset, maxOffset),
                                )
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (zoomScale > 1.2f) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                } else {
                                    zoomScale = 2.2f
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    uiState.isLoading -> {
                        CircularProgressIndicator(
                            color = ScannerColors.ElectricCyan,
                            modifier = Modifier.size(34.dp),
                        )
                    }

                    uiState.isMissingPdf -> {
                        GlassSurface(
                            level = GlassLevel.Dialog,
                            cornerRadius = 24.dp,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.pdf_missing_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(
                                count = uiState.pageCount,
                                key = { index -> "${uiState.pdfUri}_$index" },
                            ) { index ->
                                PdfViewerPageCard(
                                    pageIndex = index,
                                    totalPages = uiState.pageCount,
                                    pdfUri = uiState.pdfUri.orEmpty(),
                                    loadPageBitmap = loadPageBitmap,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfViewerPageCard(
    pageIndex: Int,
    totalPages: Int,
    pdfUri: String,
    loadPageBitmap: suspend (pageIndex: Int) -> Bitmap?,
) {
    val pageBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = pdfUri,
        key2 = pageIndex,
    ) {
        value = loadPageBitmap(pageIndex)?.asImageBitmap()
    }

    val ratio = pageBitmap?.let { bmp ->
        (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
    } ?: (3f / 4f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = pageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = stringResource(
                    R.string.editor_page_cd,
                    pageIndex + 1,
                    totalPages,
                ),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            CircularProgressIndicator(
                color = ScannerColors.ElectricCyan,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(26.dp),
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(50))
                .background(ScannerColors.NavyDeep.copy(alpha = 0.84f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = "${pageIndex + 1} / $totalPages",
                style = MaterialTheme.typography.labelSmall.tabularNums,
                color = Color.White,
            )
        }
    }
}
