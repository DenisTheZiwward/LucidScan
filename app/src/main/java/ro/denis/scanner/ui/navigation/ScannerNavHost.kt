package ro.denis.scanner.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ro.denis.scanner.BuildConfig
import ro.denis.scanner.ui.editor.PageEditorRoute
import ro.denis.scanner.ui.export.ExportStubScreen
import ro.denis.scanner.ui.home.HomeRoute
import ro.denis.scanner.ui.reorder.ReorderRoute

/** Top-level navigation graph for Scanner. */
@Composable
fun ScannerNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = ScannerRoute.HOME,
        modifier = modifier,
    ) {
        composable(ScannerRoute.HOME) {
            HomeRoute(
                onOpenComponentGallery = if (BuildConfig.DEBUG) {
                    { navController.navigate(ScannerRoute.COMPONENT_GALLERY) }
                } else {
                    null
                },
                onOpenDocument = { documentId ->
                    navController.navigate(ScannerRoute.pageEditor(documentId))
                },
            )
        }
        composable(
            route = ScannerRoute.PAGE_EDITOR,
            arguments = listOf(
                navArgument(ScannerRoute.PAGE_EDITOR_ARG_ID) {
                    type = NavType.LongType
                },
            ),
        ) {
            PageEditorRoute(
                onBack = { navController.navigateUp() },
                onReorder = { documentId ->
                    navController.navigate(ScannerRoute.reorder(documentId))
                },
                onExport = { documentId ->
                    navController.navigate(ScannerRoute.export(documentId))
                },
            )
        }
        composable(
            route = ScannerRoute.REORDER,
            arguments = listOf(
                navArgument(ScannerRoute.REORDER_ARG_ID) {
                    type = NavType.LongType
                },
            ),
        ) {
            ReorderRoute(
                onBack = { navController.navigateUp() },
            )
        }
        composable(
            route = ScannerRoute.EXPORT,
            arguments = listOf(
                navArgument(ScannerRoute.EXPORT_ARG_ID) {
                    type = NavType.LongType
                },
            ),
        ) {
            ExportStubScreen(
                onBack = { navController.navigateUp() },
            )
        }
        if (BuildConfig.DEBUG) {
            registerDebugRoutes(navController)
        }
    }
}
