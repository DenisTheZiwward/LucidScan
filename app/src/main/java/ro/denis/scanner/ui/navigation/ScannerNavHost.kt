package ro.denis.scanner.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ro.denis.scanner.BuildConfig
import ro.denis.scanner.ui.home.HomeScreen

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
            HomeScreen(
                onOpenComponentGallery = if (BuildConfig.DEBUG) {
                    { navController.navigate(ScannerRoute.COMPONENT_GALLERY) }
                } else {
                    null
                },
            )
        }
        if (BuildConfig.DEBUG) {
            registerDebugRoutes(navController)
        }
    }
}
