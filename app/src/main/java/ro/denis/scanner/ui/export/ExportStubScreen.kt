package ro.denis.scanner.ui.export

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ro.denis.scanner.R
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer

/** Placeholder screen for PDF Export until the PDF/OCR export stage is implemented. */
@Composable
fun ExportStubScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassContainer(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
        ) {
            GlassTopBar(
                title = stringResource(R.string.export_stub_title),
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
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurface(cornerRadius = 24.dp) {
                    Text(
                        text = stringResource(R.string.export_stub_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        }
    }
}
