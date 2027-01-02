/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.fonts.GoogleFontsRepository
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.components.PopupBackdropHost
import app.gyrolet.mpvrx.utils.logging.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.compose.koinInject
import kotlin.coroutines.resume
import kotlin.math.hypot

// ============================================================================
// Theme Transition Animation State & Components
// ============================================================================

/**
 * State for managing theme transition animations.
 * This class holds the animation state and provides methods to trigger transitions.
 */
@Stable
class ThemeTransitionState {
  var isAnimating by mutableStateOf(false)
    private set
  var clickPosition by mutableStateOf(Offset.Zero)
    private set
  var screenshotBitmap by mutableStateOf<Bitmap?>(null)
    private set
  var animationProgress = Animatable(0f)
    private set

  private var captureView: View? = null
  private var isCapturing = false

  fun setView(view: View?) {
    if (captureView !== view && isAnimating) finishTransition()
    captureView = view
  }

  /**
   * Capture the displayed old theme before changing the preference. Software view snapshots
   * omit hardware-rendered blur and refraction (and can fail entirely with Liquid Glass).
   * PixelCopy reads the already rendered app window, including the navigation bar's backdrop.
   */
  suspend fun startTransition(
    position: Offset,
    reduceMotion: Boolean,
    changeTheme: () -> Unit,
  ) {
    if (isAnimating || isCapturing) return
    val view = captureView
    if (reduceMotion || view == null) {
      changeTheme()
      return
    }

    isCapturing = true
    try {
      val bitmap = captureThemeFrame(view)
      if (bitmap != null) {
        if (captureView === view && view.isAttachedToWindow &&
          bitmap.width == view.width && bitmap.height == view.height
        ) {
          val location = IntArray(2)
          view.getLocationInWindow(location)
          animationProgress = Animatable(0f)
          screenshotBitmap = bitmap
          clickPosition =
            if (position == Offset.Zero) position else position - Offset(location[0].toFloat(), location[1].toFloat())
          isAnimating = true
        } else {
          bitmap.recycle()
        }
      }
      // Apply the requested change even when capture is unavailable or times out. The
      // snapshot and preference update are published together, not separated by a fixed delay.
      changeTheme()
    } finally {
      isCapturing = false
    }
  }

  fun finishTransition() {
    val oldBitmap = screenshotBitmap
    screenshotBitmap = null
    clickPosition = Offset.Zero
    isAnimating = false
    // Let Compose detach the ImageBitmap before releasing its Android backing bitmap.
    Handler(Looper.getMainLooper()).postDelayed(
      { oldBitmap?.takeUnless { it.isRecycled }?.recycle() },
      BITMAP_RECYCLE_DELAY_MS,
    )
  }

  suspend fun resetProgress() {
    animationProgress.snapTo(0f)
  }

  private companion object {
    const val BITMAP_RECYCLE_DELAY_MS = 96L
  }
}

/**
 * Copy only this activity's Compose view from its own window. Do not attempt to
 * capture secure windows or fall back to a software snapshot of hardware effects.
 * A bounded wait lets a failed capture fall through to an ordinary theme change;
 * an in-flight PixelCopy owns the bitmap until its callback, even after cancellation.
 */
private suspend fun captureThemeFrame(view: View): Bitmap? {
  if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return null
  var context = view.context
  while (context is ContextWrapper && context !is Activity) {
    context = context.baseContext
  }
  val window = (context as? Activity)?.window ?: return null
  if (view.rootView !== window.decorView ||
    (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
  ) {
    return null
  }

  val location = IntArray(2)
  view.getLocationInWindow(location)
  val source = Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
  var received: Bitmap? = null
  try {
    val completed =
      withTimeoutOrNull(THEME_CAPTURE_TIMEOUT_MS) {
        received =
          suspendCancellableCoroutine<Bitmap?> { continuation ->
            val bitmap =
              try {
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
              } catch (_: OutOfMemoryError) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
              }
            try {
              PixelCopy.request(
                window,
                source,
                bitmap,
                { result ->
                  if (result == PixelCopy.SUCCESS) {
                    continuation.resume(bitmap) { _, undelivered, _ -> undelivered.recycle() }
                  } else {
                    bitmap.recycle()
                    continuation.resume(null)
                  }
                },
                Handler(Looper.getMainLooper()),
              )
            } catch (_: IllegalArgumentException) {
              bitmap.recycle()
              continuation.resume(null)
            }
          }
        true
      } == true
    // Timeout can win even after a successful resume, so release any received
    // bitmap unless the caller has actually taken ownership of it.
    return if (completed) received.also { received = null } else null
  } finally {
    received?.recycle()
  }
}

private const val THEME_CAPTURE_TIMEOUT_MS = 300L

/**
 * CompositionLocal to provide ThemeTransitionState down the composition tree
 */
val LocalThemeTransitionState = staticCompositionLocalOf<ThemeTransitionState?> { null }

/** Dark counterpart of the selected app palette, even while the app itself is using light mode. */
internal val LocalDarkAppColorScheme = staticCompositionLocalOf<ColorScheme?> { null }

@Composable
fun rememberThemeTransitionState(): ThemeTransitionState = remember { ThemeTransitionState() }

/**
 * Reveals the new theme below a frozen frame of the old theme. The old frame is
 * removed by a feathered radial alpha mask, which gives the transition the soft
 * blur edge used by Telegram-style theme switches without blurring text or video.
 */
@Composable
private fun ThemeTransitionOverlay(
  state: ThemeTransitionState,
  content: @Composable () -> Unit,
) {
  val view = LocalView.current
  val reduceMotion = LocalMotionPolicy.current.reduceMotion
  val featherPx = with(LocalDensity.current) { THEME_REVEAL_FEATHER.toPx() }
  val bitmap = state.screenshotBitmap
  val progress = state.animationProgress.value

  DisposableEffect(view, state) {
    state.setView(view)
    onDispose { state.setView(null) }
  }

  LaunchedEffect(state.isAnimating, bitmap, reduceMotion) {
    if (!state.isAnimating || bitmap == null) return@LaunchedEffect

    state.resetProgress()
    // Give the newly selected Material color scheme one frame to settle below the snapshot.
    withFrameNanos { }
    if (reduceMotion) {
      state.animationProgress.snapTo(1f)
    } else {
      // Keep the frozen frame opaque while the new theme finishes its root recomposition.
      kotlinx.coroutines.delay(THEME_CONTENT_SETTLE_DELAY_MS.toLong())
      state.animationProgress.animateTo(
        targetValue = 1f,
        animationSpec =
          tween(
            durationMillis = THEME_REVEAL_DURATION_MS,
            easing = FastOutSlowInEasing,
          ),
      )
    }
    state.finishTransition()
  }

  Box(modifier = Modifier.fillMaxSize()) {
    content()

    if (bitmap != null && state.isAnimating) {
      val frozenFrame = remember(bitmap) { bitmap.asImageBitmap() }
      Image(
        bitmap = frozenFrame,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        modifier =
          Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
              val center =
                state.clickPosition.takeUnless { it == Offset.Zero }
                  ?: Offset(size.width / 2f, size.height / 2f)
              val maxRadius =
                maxOf(
                  hypot(center.x, center.y),
                  hypot(size.width - center.x, center.y),
                  hypot(center.x, size.height - center.y),
                  hypot(size.width - center.x, size.height - center.y),
                )
              val revealRadius = (maxRadius + featherPx) * progress
              val maskRadius = (revealRadius + featherPx).coerceAtLeast(1f)
              val clearStop = ((revealRadius - featherPx) / maskRadius).coerceIn(0f, 1f)
              val softStop = (revealRadius / maskRadius).coerceIn(clearStop, 1f)
              val mask =
                Brush.radialGradient(
                  colorStops =
                    arrayOf(
                      0f to Color.Transparent,
                      clearStop to Color.Transparent,
                      softStop to Color.Black.copy(alpha = 0.28f),
                      1f to Color.Black,
                    ),
                  center = center,
                  radius = maskRadius,
                )

              onDrawWithContent {
                drawContent()
                if (progress > 0f) {
                  drawRect(brush = mask, blendMode = BlendMode.DstIn)
                }
              }
            }.pointerInput(Unit) {
              awaitPointerEventScope {
                while (true) {
                  awaitPointerEvent().changes.forEach { it.consume() }
                }
              }
            },
      )
    }
  }
}

private const val THEME_CONTENT_SETTLE_DELAY_MS = 100
private const val THEME_REVEAL_DURATION_MS = 650
private val THEME_REVEAL_FEATHER = 30.dp

@Composable
private fun ThemeTransitionContent(content: @Composable () -> Unit) {
  val state = LocalThemeTransitionState.current

  if (state != null) {
    ThemeTransitionOverlay(state = state, content = content)
  } else {
    content()
  }
}

// ============================================================================
// Main Theme
// ============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MpvrxTheme(
  transitionState: ThemeTransitionState = rememberThemeTransitionState(),
  // The isolated :crash process registers only PreferencesModule, not domainModule.
  // It must not try to resolve GoogleFontsRepository while drawing the recovery UI.
  loadDownloadedFonts: Boolean = true,
  hostToasts: Boolean = true,
  content: @Composable () -> Unit,
) {
  val preferences = koinInject<AppearancePreferences>()
  val darkMode by preferences.darkMode.collectAsState()
  val amoledMode by preferences.amoledMode.collectAsState()
  val appTheme by preferences.appTheme.collectAsState()
  val customTheme by preferences.customTheme.collectAsState()
  val selectedCustomThemeName by preferences.selectedCustomThemeName.collectAsState()
  val useSystemFont by preferences.useSystemFont.collectAsState()
  val googleFontFamily by preferences.googleFontFamily.collectAsState()
  val googleFontRevision by preferences.googleFontRevision.collectAsState()
  val googleFontsRepository =
    if (loadDownloadedFonts) koinInject<GoogleFontsRepository>() else null
  val darkTheme = isSystemInDarkTheme()
  val configuration = LocalConfiguration.current
  val context = LocalContext.current
  val localeNeedsSystemFont =
    remember(configuration) {
      localeRequiresSystemFont(configuration.locales[0])
    }
  val downloadedFontFamily =
    remember(googleFontFamily, googleFontRevision, googleFontsRepository) {
      googleFontFamily
        .takeIf { it.isNotBlank() }
        ?.let {
          googleFontsRepository
            ?.fontFile(it)
            ?.let { file ->
              runCatching { FontFamily(Typeface.createFromFile(file)) }
                .onFailure { Log.w("MpvrxTheme", "Could not load downloaded app font", it) }
                .getOrNull()
            }
        }
    }
  // An explicitly downloaded font wins over the locale-based default (#1210): the locale
  // check only guards the built-in rounded font, which lacks non-Latin glyphs. Glyphs the
  // downloaded family does not cover fall back to the system font at render time.
  val resolvedFontFamily =
    when {
      useSystemFont -> FontFamily.SansSerif
      downloadedFontFamily != null -> downloadedFontFamily
      localeNeedsSystemFont -> FontFamily.SansSerif
      else -> GoogleSansRounded
    }
  val typography =
    remember(resolvedFontFamily, downloadedFontFamily, useSystemFont, localeNeedsSystemFont) {
      if (useSystemFont || (localeNeedsSystemFont && downloadedFontFamily == null)) {
        SystemTypography
      } else {
        typographyWithFontFamily(
          fontFamily = resolvedFontFamily,
          displayFontFamily =
            if (downloadedFontFamily == null) {
              GoogleSansExpressiveDisplay
            } else {
              resolvedFontFamily
            },
        )
      }
    }
  val emphasizedTypography = remember(typography) { emphasizedTypography(typography) }

  val useDarkTheme =
    when (darkMode) {
      DarkMode.Dark -> true
      DarkMode.Light -> false
      DarkMode.System -> darkTheme
    }
  val wallpaperTheme =
    remember(customTheme, selectedCustomThemeName) {
      resolveSelectedWallpaperTheme(customTheme, selectedCustomThemeName)
    }

  val darkColorScheme =
    resolveAppColorScheme(
      context = context,
      appTheme = appTheme,
      wallpaperTheme = wallpaperTheme,
      useDarkTheme = true,
      amoledMode = amoledMode,
    )
  val colorScheme =
    if (useDarkTheme) {
      darkColorScheme
    } else {
      resolveAppColorScheme(
        context = context,
        appTheme = appTheme,
        wallpaperTheme = wallpaperTheme,
        useDarkTheme = false,
        amoledMode = amoledMode,
      )
    }

  // Provide theme transition state first, OUTSIDE MaterialExpressiveTheme
  CompositionLocalProvider(
    LocalSpacing provides Spacing(),
    LocalThemeTransitionState provides transitionState,
    LocalMotionPolicy provides rememberMotionPolicy(),
    LocalAppFontFamily provides resolvedFontFamily,
    LocalEmphasizedTypography provides emphasizedTypography,
    LocalDarkAppColorScheme provides darkColorScheme,
  ) {
    ThemeTransitionContent {
      MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = AppShapes,
        motionScheme = MotionScheme.expressive(),
        content = {
          ProvideTvFocusRipple {
            app.gyrolet.mpvrx.ui.utils.ProvideAppHaptics {
              PopupBackdropHost {
                if (hostToasts) {
                  app.gyrolet.mpvrx.ui.components
                    .AppToastHost(content)
                } else {
                  content()
                }
              }
            }
          }
        },
      )
    }
  }
}

internal fun resolveAppColorScheme(
  context: Context,
  appTheme: AppTheme,
  wallpaperTheme: CustomThemeDefinition?,
  useDarkTheme: Boolean,
  amoledMode: Boolean,
): ColorScheme =
  wallpaperTheme?.takeIf { it.name == WALLPAPER_DERIVED_THEME_NAME }?.let { definition ->
    if (useDarkTheme) definition.darkColorScheme(amoledMode) else definition.lightColorScheme()
  } ?: when {
    appTheme.isDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      when {
        useDarkTheme && amoledMode -> {
          dynamicDarkColorScheme(context).copy(
            background = backgroundPureBlack,
            surface = surfacePureBlack,
            surfaceDim = surfaceDimPureBlack,
            surfaceBright = surfaceBrightPureBlack,
            surfaceContainerLowest = surfaceContainerLowestPureBlack,
            // AMOLED keeps the background fully black while preference tiles share
            // one neutral raised tone. Previously "Low" was nearly black and
            // "High" was tinted, so adjacent settings looked unrelated.
            surfaceContainerLow = surfaceContainerHighPureBlack,
            surfaceContainer = surfaceContainerHighPureBlack,
            surfaceContainerHigh = surfaceContainerHighPureBlack,
            surfaceContainerHighest = surfaceContainerHighestPureBlack,
          )
        }
        useDarkTheme -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context).withComfortableLightSurfaces()
      }
    }
    useDarkTheme && amoledMode -> appTheme.getAmoledColorScheme()
    useDarkTheme -> appTheme.getDarkColorScheme()
    else -> appTheme.getLightColorScheme()
  }

/** Keeps wallpaper-derived accents while replacing near-white full-screen surfaces. */
private fun ColorScheme.withComfortableLightSurfaces(): ColorScheme {
  val base = Color(0xFFF7F5F8)

  fun tint(amount: Float) =
    androidx.compose.ui.graphics
      .lerp(base, primary, amount)

  return copy(
    background = tint(0.018f),
    surface = tint(0.018f),
    surfaceDim = tint(0.085f),
    surfaceBright = Color(0xFFFBF9FC),
    surfaceContainerLowest = Color(0xFFFBF9FC),
    surfaceContainerLow = tint(0.030f),
    surfaceContainer = tint(0.050f),
    surfaceContainerHigh = tint(0.072f),
    surfaceContainerHighest = tint(0.098f),
  )
}

enum class DarkMode(
  @StringRes val titleRes: Int,
) {
  Dark(R.string.pref_appearance_darkmode_dark),
  Light(R.string.pref_appearance_darkmode_light),
  System(R.string.pref_appearance_darkmode_system),
}

private const val RIPPLE_DRAGGED_ALPHA = .5f
private const val RIPPLE_FOCUSED_ALPHA = .6f
private const val RIPPLE_HOVERED_ALPHA = .4f
private const val RIPPLE_PRESSED_ALPHA = .6f

// The default ~10% focus tint is invisible from couch distance; rows from libraries rely on it.
// D-pad scrolling also keeps the focused item away from the screen edges on every TV.
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
private fun ProvideTvFocusRipple(content: @Composable () -> Unit) {
  val isTelevision =
    app.gyrolet.mpvrx.utils.device.DeviceFormFactor
      .isTelevision(LocalContext.current)
  if (!isTelevision) {
    content()
    return
  }
  CompositionLocalProvider(
    LocalBringIntoViewSpec provides app.gyrolet.mpvrx.ui.tv.TvBringIntoViewSpec,
    LocalRippleConfiguration provides
      RippleConfiguration(
        color = MaterialTheme.colorScheme.primary,
        rippleAlpha =
          RippleAlpha(
            draggedAlpha = RIPPLE_DRAGGED_ALPHA,
            focusedAlpha = TV_RIPPLE_FOCUSED_ALPHA,
            hoveredAlpha = RIPPLE_HOVERED_ALPHA,
            pressedAlpha = RIPPLE_PRESSED_ALPHA,
          ),
      ),
    content = content,
  )
}

private const val TV_RIPPLE_FOCUSED_ALPHA = .32f

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
val playerRippleConfiguration
  @Composable get() =
    RippleConfiguration(
      color = MaterialTheme.colorScheme.primaryContainer,
      rippleAlpha =
        RippleAlpha(
          draggedAlpha = RIPPLE_DRAGGED_ALPHA,
          focusedAlpha = RIPPLE_FOCUSED_ALPHA,
          hoveredAlpha = RIPPLE_HOVERED_ALPHA,
          pressedAlpha = RIPPLE_PRESSED_ALPHA,
        ),
    )
