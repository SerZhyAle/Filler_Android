package com.sza.filler.wear.ui.navigation

/**
 * Route identifiers for the watch [androidx.wear.compose.navigation.SwipeDismissableNavHost] (FILLER-0088).
 * Kept flat and stable so FILLER-0089 can plug full About actions and companion sync into the same graph.
 */
object WearRoutes {
    const val MAIN = "main"
    const val SCREEN_SETTINGS = "settings/screen"
    const val LANGUAGE_SETTINGS = "settings/language"
    const val ABOUT = "settings/about"
}
