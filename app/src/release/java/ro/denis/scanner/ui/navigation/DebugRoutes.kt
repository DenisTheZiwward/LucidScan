package ro.denis.scanner.ui.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController

/** No-op in release builds; debug destinations are excluded. */
internal fun NavGraphBuilder.registerDebugRoutes(navController: NavHostController) = Unit
