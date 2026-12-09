package ro.denis.scanner.ui.navigation

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ro.denis.scanner.BuildConfig
import ro.denis.scanner.ui.crop.CropRoute
import ro.denis.scanner.ui.editor.PageEditorRoute
import ro.denis.scanner.ui.filters.FilterRoute
import ro.denis.scanner.ui.home.HomeRoute
import ro.denis.scanner.ui.merge.MergeRoute
import ro.denis.scanner.ui.pdfviewer.PdfViewerRoute
import ro.denis.scanner.ui.reorder.ReorderRoute
import ro.denis.scanner.ui.settings.OcrLanguagesRoute
import ro.denis.scanner.ui.settings.SettingsRoute

/** Top-level navigation graph for Lucid Scan with smooth 120 Hz spring transitions. */
@Composable
fun ScannerNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val slideSpec = spring<IntOffset>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
    val fadeSpec = tween<Float>(durationMillis = 220)

    NavHost(
        navController = navController,
        startDestination = ScannerRoute.HOME,
        enterTransition = {
            slideInHorizontally(animationSpec = slideSpec) { width -> width / 4 } +
                fadeIn(animationSpec = fadeSpec)
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = slideSpec) { width -> -width / 6 } +
                fadeOut(animationSpec = fadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = slideSpec) { width -> -width / 6 } +
                fadeIn(animationSpec = fadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = slideSpec) { width -> width / 4 } +
                fadeOut(animationSpec = fadeSpec)
        },
        modifier = modifier,
    ) {
        composable(ScannerRoute.HOME) {
            HomeRoute(
                onOpenSettings = {
                    navController.navigate(ScannerRoute.SETTINGS)
                },
                onOpenDocument = { documentId ->
                    navController.navigate(ScannerRoute.pageEditor(documentId))
                },
                onOpenMerge = { documentIds ->
                    navController.navigate(ScannerRoute.merge(documentIds))
                },
                onOpenPdfViewer = { documentId ->
                    navController.navigate(ScannerRoute.pdfViewer(documentId))
                },
            )
        }
        composable(ScannerRoute.SETTINGS) {
            SettingsRoute(
                onBack = { navController.navigateUp() },
                onOpenOcrLanguages = { navController.navigate(ScannerRoute.OCR_LANGUAGES) },
            )
        }
        composable(ScannerRoute.OCR_LANGUAGES) {
            OcrLanguagesRoute(
                onBack = { navController.navigateUp() },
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
                onCrop = { documentId, pageId ->
                    navController.navigate(ScannerRoute.crop(documentId, pageId))
                },
                onReorder = { documentId ->
                    navController.navigate(ScannerRoute.reorder(documentId))
                },
                onOpenFilters = { documentId, pageIndex ->
                    navController.navigate(ScannerRoute.filters(documentId, pageIndex))
                },
                onOpenPdfViewer = { documentId ->
                    navController.navigate(ScannerRoute.pdfViewer(documentId))
                },
                onOpenOcrLanguages = { navController.navigate(ScannerRoute.OCR_LANGUAGES) },
            )
        }
        composable(
            route = ScannerRoute.CROP,
            arguments = listOf(
                navArgument(ScannerRoute.CROP_ARG_DOC_ID) {
                    type = NavType.LongType
                },
                navArgument(ScannerRoute.CROP_ARG_PAGE_ID) {
                    type = NavType.LongType
                },
            ),
        ) {
            CropRoute(
                onBack = { navController.navigateUp() },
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
            route = ScannerRoute.FILTERS,
            arguments = listOf(
                navArgument(ScannerRoute.FILTERS_ARG_DOC_ID) {
                    type = NavType.LongType
                },
                navArgument(ScannerRoute.FILTERS_ARG_PAGE_INDEX) {
                    type = NavType.IntType
                },
            ),
        ) {
            FilterRoute(
                onBack = { navController.navigateUp() },
            )
        }
        composable(
            route = ScannerRoute.PDF_VIEWER,
            arguments = listOf(
                navArgument(ScannerRoute.PDF_VIEWER_ARG_ID) {
                    type = NavType.LongType
                },
            ),
        ) {
            PdfViewerRoute(
                onBack = { navController.navigateUp() },
            )
        }
        composable(
            route = ScannerRoute.MERGE,
            arguments = listOf(
                navArgument(ScannerRoute.MERGE_ARG_IDS) {
                    type = NavType.StringType
                },
            ),
        ) {
            MergeRoute(
                onBack = { navController.navigateUp() },
                onMergeCompleted = {
                    navController.popBackStack(ScannerRoute.HOME, inclusive = false)
                },
                onOpenEditableDocument = { newDocId ->
                    navController.navigate(ScannerRoute.pageEditor(newDocId)) {
                        popUpTo(ScannerRoute.HOME) { inclusive = false }
                    }
                },
            )
        }
    }
}
