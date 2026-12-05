package ro.denis.scanner.ui.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import ro.denis.scanner.ui.gallery.ComponentGalleryScreen

/** Registers debug-only destinations in debug builds. */
internal fun NavGraphBuilder.registerDebugRoutes(navController: NavHostController) {
    composable(ScannerRoute.COMPONENT_GALLERY) {
        ComponentGalleryScreen(
            onBack = { navController.navigateUp() },
        )
    }
}
