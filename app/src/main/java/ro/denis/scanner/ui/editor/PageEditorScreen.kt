package ro.denis.scanner.ui.editor

import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import java.io.File

/** Route composable connecting [PageEditorViewModel] to the Page Editor stub screen. */
@Composable
fun PageEditorRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PageEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PageEditorScreen(
        uiState = uiState,
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * Stage 3 Page Editor stub screen showing the captured document name, swipeable ordered pages,
 * and a `current / total` page indicator pill.
 */
@Composable
fun PageEditorScreen(
    uiState: PageEditorUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlassTopBar(
                    title = uiState.document?.name ?: stringResource(R.string.editor_default_title),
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
                        .hazeSource(state = hazeState, zIndex = 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        uiState.isLoading -> {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        uiState.pages.isEmpty() -> {
                            GlassSurface(
                                cornerRadius = 24.dp,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_no_pages),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        }

                        else -> {
                            val pagerState = rememberPagerState(
                                initialPage = 0,
                                pageCount = { uiState.pages.size },
                            )
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                HorizontalPager(
                                    state = pagerState,
                                    contentPadding = PaddingValues(horizontal = 32.dp),
                                    pageSpacing = 16.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) { pageIndex ->
                                    val page = uiState.pages[pageIndex]
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(3f / 4f)
                                                .shadow(
                                                    elevation = 20.dp,
                                                    shape = RoundedCornerShape(12.dp),
                                                    clip = false,
                                                )
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AsyncImage(
                                                model = File(page.displayPath),
                                                contentDescription = stringResource(
                                                    R.string.editor_page_cd,
                                                    pageIndex + 1,
                                                    uiState.pages.size,
                                                ),
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }

                                GlassSurface(
                                    cornerRadius = 24.dp,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                                ) {
                                    Text(
                                        text = "${pagerState.currentPage + 1} / ${uiState.pages.size}",
                                        style = MaterialTheme.typography.labelMedium.tabularNums,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                GlassSurface(
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.editor_stub_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }
}
