package com.tomer.ontheway.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = BrandAccent,
    onPrimary = Color.White,
    primaryContainer = SkyContainerLight,
    onPrimaryContainer = BrandDark,
    secondary = SlateOnSurfaceVariantLight,
    onSecondary = Color.White,
    secondaryContainer = SlateContainerLight,
    onSecondaryContainer = BrandDark,
    background = BrandBg,
    onBackground = SlateOnSurfaceLight,
    surface = SlateSurfaceLight,
    onSurface = SlateOnSurfaceLight,
    surfaceVariant = SlateContainerLight,
    onSurfaceVariant = SlateOnSurfaceVariantLight,
    // Mirrors DarkColors' own surface-container mapping below (same M3 components read these roles
    // instead of `surface`/`surfaceVariant` directly): left unset, they fell back to M3's own
    // baseline neutral-variant palette, which for a default (non-seeded) light scheme is a
    // noticeably purple-tinted light gray - this is the "grayish-lavender" the pull-to-refresh
    // indicator's circle rendered as in light mode instead of this app's white card surface.
    surfaceContainerLowest = BrandBg, // level with the screen background
    surfaceContainerLow = SlateSurfaceLight, // ModalBottomSheet/ElevatedCard/NavigationDrawer - same white as the cards
    surfaceContainer = SlateContainerLight, // DropdownMenu
    surfaceContainerHigh = SlateSurfaceLight, // AlertDialog - "the card white"
    surfaceContainerHighest = SlateSurfaceLight, // plain (non-elevated) Card default + the pull-to-refresh indicator's container (white, Gmail-style - the indicator's own shadowElevation provides the separation from the background)
    inverseSurface = BrandDark,
    inverseOnSurface = Color.White,
    outline = SlateOutlineLight,
    outlineVariant = BrandBorder,
    error = RoseOnContainerLight,
    onError = Color.White,
    errorContainer = RoseContainerLight,
    onErrorContainer = RoseOnContainerLight,
    tertiary = EmeraldOnContainerLight,
    tertiaryContainer = EmeraldContainerLight,
    onTertiaryContainer = EmeraldOnContainerLight,
)

private val DarkColors = darkColorScheme(
    primary = BrandSky,
    onPrimary = BrandDarkSurface,
    primaryContainer = SkyContainerDark,
    onPrimaryContainer = Color.White,
    secondary = SlateOnSurfaceVariantDark,
    onSecondary = BrandDarkSurface,
    secondaryContainer = SlateContainerDark,
    onSecondaryContainer = Color.White,
    background = BrandDarkSurface,
    onBackground = SlateOnSurfaceDark,
    surface = BrandDarkSurfaceVariant,
    onSurface = SlateOnSurfaceDark,
    surfaceVariant = SlateContainerDark,
    onSurfaceVariant = SlateOnSurfaceVariantDark,
    // M3 components that don't take an explicit color (ModalBottomSheet, AlertDialog, DropdownMenu,
    // the pull-to-refresh indicator's container, the raw Snackbar, ...) read one of these surface
    // roles rather than `surface`/`surfaceVariant` directly - left unset, they fall back to M3's own
    // generic neutral-gray baseline palette instead of this app's navy, which is why the details
    // sheet and the refresh indicator rendered gray-black instead of matching the rest of the dark
    // theme. Mapped here (once, at the theme level) rather than passing a per-component
    // containerColor override everywhere one of these roles is used.
    surfaceContainerLowest = BrandDarkSurface, // darkest - level with the screen background
    surfaceContainerLow = BrandDarkSurfaceVariant, // ModalBottomSheet/ElevatedCard/NavigationDrawer - same navy as `surface` (the cards)
    surfaceContainer = SlateContainerDark, // DropdownMenu
    surfaceContainerHigh = BrandDarkSurfaceVariant, // AlertDialog + the pull-to-refresh indicator's container - "the card navy", per design
    surfaceContainerHighest = SlateOutlineDark, // plain (non-elevated) Card default - lightest in the ramp
    // Inverted on purpose (a Snackbar is meant to pop against the surrounding theme), but still from
    // the brand palette instead of M3's generic baseline gray: a light, brand-neutral bar with dark
    // navy text, rather than a plain Material gray chip.
    inverseSurface = SlateSurfaceLight,
    inverseOnSurface = BrandDark,
    outline = SlateOutlineDark,
    outlineVariant = SlateOutlineDark,
    error = RoseDark,
    onError = BrandDarkSurface,
    errorContainer = RoseContainerDark,
    onErrorContainer = RoseOnContainerDark,
    tertiary = EmeraldDark,
    tertiaryContainer = EmeraldContainerDark,
    onTertiaryContainer = EmeraldOnContainerDark,
)

/**
 * The app's *effective* dark/light state for the composition currently rendering - i.e. whatever
 * [OnTheWayTheme] was actually given for `darkTheme` (the in-app theme setting, resolved against
 * the system setting only when that setting is "follow system"), never the raw system setting by
 * itself. Any color-selection logic that needs to know "are we dark right now" (as opposed to
 * reading a role straight off [MaterialTheme.colorScheme]) must read this instead of calling
 * `isSystemInDarkTheme()` directly - that call bypasses the in-app override entirely and answers a
 * different question (what the *phone* is set to, not what the *app* is rendering), which is what
 * let the progress bar/status pill colors in `PackageDisplay.kt` and `PackageCard.kt` go wrong
 * whenever the two didn't match (e.g. app set to light while the phone's own schedule had already
 * flipped to dark).
 */
val LocalAppDarkTheme = staticCompositionLocalOf { false }

/**
 * Material 3 theme built from design-ref/on_the_way.html's brand palette. Dynamic color defaults
 * to off: the whole point of this theme is to match that mockup's specific slate/sky/emerald/rose
 * palette, which a per-device Material You wallpaper color would otherwise override on API 31+.
 * `darkTheme` is the caller's resolved *effective* theme (in-app setting, or the system setting
 * when that setting is "follow system" - see [AppViewModel]/`OnTheWayApp`'s own resolution) - this
 * composable doesn't know or care which; it just renders whatever it's given and exposes it via
 * [LocalAppDarkTheme] for anything further down the tree that needs to branch on it.
 */
@Composable
fun OnTheWayTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }

    // Keeps the Activity window's own status/navigation bar icon colors in sync with the app's
    // effective theme, the same way Material3's ModalBottomSheet/Dialog windows already decide
    // their own icon color from their content color (`contentColor.isDark()` in
    // ModalBottomSheet.android.kt) rather than from the raw system setting - without this, the
    // Activity window (set up once, statically, by `enableEdgeToEdge()` in MainActivity.onCreate)
    // never re-evaluates after that, so it drifts from the app's theme the moment the in-app
    // setting and the phone's system theme disagree, and never corrects itself afterward - a
    // `SideEffect` re-running on every `darkTheme` recomposition (an in-app toggle, or the system
    // theme changing while on "follow system") is what makes it track live instead of only once.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalAppDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OnTheWayTypography,
            shapes = OnTheWayShapes,
            content = content,
        )
    }
}

/** Light colours for [content] alone, whatever the app's theme - for a picture that leaves the app. Doesn't touch the window's system bars. */
@Composable
fun OnTheWayLightContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppDarkTheme provides false) {
        MaterialTheme(colorScheme = LightColors, typography = OnTheWayTypography, shapes = OnTheWayShapes, content = content)
    }
}
