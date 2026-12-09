package ro.denis.scanner.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.rememberGlassPressInteraction
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Liquid Glass document grid card showing the 3:4 page thumbnail, PDF readiness badge, title,
 * Romanian short date, page count, and numbered multi-selection indicator when active.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentCard(
    document: Document,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean = false,
    selectionOrder: Int? = null,
) {
    val haptic = LocalHapticFeedback.current
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled = true)
    val formattedDate = remember(document.updatedAt) { formatShortDateRo(document.updatedAt) }
    val pagesText = pluralStringResource(
        id = R.plurals.page_count,
        count = document.pageCount,
        document.pageCount,
    )
    val isSelected = selectionOrder != null

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
        cornerRadius = 24.dp,
        borderColor = if (isSelected) ScannerColors.ElectricCyan else ScannerColors.GlassBorder,
        borderWidth = if (isSelected) 2.dp else 1.dp,
        tintColor = if (isSelected) ScannerColors.GlassTintElevated else ScannerColors.GlassTint,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF1F5F9)),
                contentAlignment = Alignment.Center,
            ) {
                val context = LocalContext.current
                val thumbnailPath = document.thumbnailPath
                if (!thumbnailPath.isNullOrBlank()) {
                    val cacheKey = "$thumbnailPath:${document.updatedAt}"
                    val request = remember(cacheKey) {
                        ImageRequest.Builder(context)
                            .data(File(thumbnailPath))
                            .memoryCacheKey(cacheKey)
                            .diskCacheKey(cacheKey)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(
                            R.string.home_document_preview_cd,
                            document.name,
                        ),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = ScannerColors.Outline,
                        modifier = Modifier.size(40.dp),
                    )
                }

                if (!document.pdfUri.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ScannerColors.NavyDeep.copy(alpha = 0.88f))
                            .border(
                                width = 1.dp,
                                color = ScannerColors.ElectricCyan.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_badge_pdf),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = ScannerColors.ElectricCyan,
                        )
                    }
                }

                if (isSelectionMode || isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    ScannerColors.ElectricCyan
                                } else {
                                    ScannerColors.NavyDeep.copy(alpha = 0.72f)
                                },
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) {
                                    ScannerColors.OnElectricCyan.copy(alpha = 0.25f)
                                } else {
                                    Color.White.copy(alpha = 0.75f)
                                },
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selectionOrder != null) {
                            Text(
                                text = selectionOrder.toString(),
                                style = MaterialTheme.typography.labelMedium.tabularNums.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = ScannerColors.OnElectricCyan,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = document.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$formattedDate · $pagesText",
                        style = MaterialTheme.typography.labelMedium.tabularNums,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMenuClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.menu_more_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

private val SHORT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("ro-RO"))

private fun formatShortDateRo(timestampMillis: Long): String =
    Instant.ofEpochMilli(timestampMillis)
        .atZone(ZoneId.systemDefault())
        .format(SHORT_DATE_FORMATTER)
