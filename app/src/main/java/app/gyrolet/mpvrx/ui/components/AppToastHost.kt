/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.components

import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.gyrolet.mpvrx.MainActivity
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.browser.NavigationBarState
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val LocalAppToastHost = staticCompositionLocalOf { false }
private const val MAX_QUEUED_TOASTS = 6
private const val MAX_VISIBLE_TOASTS = 3
private const val TOAST_ANIMATION_MS = 200

// Equal horizontal insets preserve the window's center when a landscape cutout or
// navigation bar occupies only one edge. Delegate reads so inset animations stay live.
private class CenteredToastInsets(
  private val insets: WindowInsets,
) : WindowInsets {
  override fun getLeft(
    density: Density,
    layoutDirection: LayoutDirection,
  ): Int = maxOf(insets.getLeft(density, layoutDirection), insets.getRight(density, layoutDirection))

  override fun getRight(
    density: Density,
    layoutDirection: LayoutDirection,
  ): Int = getLeft(density, layoutDirection)

  override fun getTop(density: Density): Int = insets.getTop(density)

  override fun getBottom(density: Density): Int = insets.getBottom(density)
}

private class AppToastPresentation(
  val toast: AppToastMessage,
  val order: Long,
) {
  var exiting by mutableStateOf(false)
}

private interface AppToastHostSink : AppToastSink {
  fun clear()

  fun interacting(
    id: Long,
    active: Boolean,
  )
}

@Composable
internal fun AppToastHost(content: @Composable () -> Unit) {
  if (LocalAppToastHost.current) {
    content()
    return
  }
  val preferences = koinInject<PlayerPreferences>()
  val enabled by preferences.showAppToasts.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val activity = LocalActivity.current
  val view = LocalView.current
  val accessibility = LocalAccessibilityManager.current
  val safeDrawing = WindowInsets.safeDrawing
  val toastInsets = remember(safeDrawing) { CenteredToastInsets(safeDrawing) }
  val owner = remember { Any() }
  val messages = remember { mutableStateMapOf<Long, AppToastPresentation>() }
  val cleanupScope = rememberCoroutineScope()
  val reducedMotion = AppMotion.shouldReduceMotion()
  val density = LocalDensity.current
  val browserBottomClearance = if (activity is MainActivity) NavigationBarState.bottomOverlayClearance else 0.dp
  val bottomPadding by animateDpAsState(
    targetValue = maxOf(32.dp, browserBottomClearance),
    animationSpec = if (reducedMotion) snap() else AppMotion.Spatial.StandardDp,
    label = "toastBottomPadding",
  )
  var frontToastSize by remember { mutableStateOf(IntSize.Zero) }
  val toastBackdrop = rememberHazeState()
  val stackPeek = with(density) { 8.dp.toPx() }
  val enterDistance = with(density) { 16.dp.toPx() }
  val sink =
    remember(lifecycle, activity, view, accessibility, reducedMotion) {
      object : AppToastHostSink {
        private var nextOrder = 0L
        private val expiryJobs = mutableMapOf<Long, Job>()
        private val removalJobs = mutableMapOf<Long, Job>()
        private val interactingIds = mutableSetOf<Long>()

        override fun clear() {
          expiryJobs.values.forEach { it.cancel() }
          removalJobs.values.forEach { it.cancel() }
          expiryJobs.clear()
          removalJobs.clear()
          interactingIds.clear()
          messages.clear()
        }

        override fun show(message: AppToastMessage): Boolean {
          if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            !view.isAttachedToWindow ||
            activity?.isInPictureInPictureMode == true
          ) {
            return false
          }
          if (message.id !in messages && messages.size >= MAX_QUEUED_TOASTS) {
            messages.values.minByOrNull { it.order }?.toast?.id?.let { oldest ->
              expiryJobs.remove(oldest)?.cancel()
              removalJobs.remove(oldest)?.cancel()
              interactingIds.remove(oldest)
              messages.remove(oldest)
            }
          }
          removalJobs.remove(message.id)?.cancel()
          messages[message.id] = AppToastPresentation(message, ++nextOrder)
          scheduleExpiry(message)
          return true
        }

        override fun dismiss(id: Long) {
          val dismissed = messages[id] ?: return
          if (dismissed.exiting) return
          expiryJobs.remove(id)?.cancel()
          interactingIds.remove(id)
          if (reducedMotion) {
            messages.remove(id)
            return
          }
          dismissed.exiting = true
          removalJobs[id] =
            cleanupScope.launch {
              delay(TOAST_ANIMATION_MS.toLong())
              if (messages[id] === dismissed) messages.remove(id)
              removalJobs.remove(id)
            }
        }

        override fun interacting(
          id: Long,
          active: Boolean,
        ) {
          val entry = messages[id] ?: return
          if (entry.exiting) return
          if (active) {
            interactingIds.add(id)
            expiryJobs.remove(id)?.cancel()
          } else if (interactingIds.remove(id)) {
            scheduleExpiry(entry.toast)
          }
        }

        private fun scheduleExpiry(message: AppToastMessage) {
          expiryJobs.remove(message.id)?.cancel()
          if (message.type == AppToastType.Loading || message.id in interactingIds) return
          val timeout = if (message.duration == AppToast.LENGTH_LONG) 6_000L else 3_500L
          val recommended =
            accessibility?.calculateRecommendedTimeoutMillis(
              timeout,
              containsIcons = true,
              containsText = true,
              containsControls = true,
            ) ?: timeout
          // Accessibility can ask to keep a toast until it is explicitly dismissed.
          if (recommended >= Int.MAX_VALUE) return
          expiryJobs[message.id] =
            cleanupScope.launch {
              delay(recommended)
              expiryJobs.remove(message.id)
              dismiss(message.id)
            }
        }
      }
    }
  DisposableEffect(owner, lifecycle, sink, enabled) {
    fun activate() {
      if (enabled) AppToastRouter.register(owner, sink)
    }

    fun deactivate() {
      AppToastRouter.unregister(owner)
      sink.clear()
    }
    if (!enabled) AppToastRouter.clearPending()
    val observer =
      LifecycleEventObserver { _, event ->
        when (event) {
          Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> activate()
          Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY -> deactivate()
          else -> Unit
        }
      }
    val attachment =
      object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
          if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) activate()
        }

        override fun onViewDetachedFromWindow(view: View) = deactivate()
      }
    lifecycle.addObserver(observer)
    view.addOnAttachStateChangeListener(attachment)
    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) activate()
    onDispose {
      lifecycle.removeObserver(observer)
      view.removeOnAttachStateChangeListener(attachment)
      deactivate()
    }
  }
  CompositionLocalProvider(LocalAppToastHost provides true) {
    Box(Modifier.fillMaxSize()) {
      // Capture the app only while needed; toast surfaces must never sample their own stack.
      Box(
        Modifier
          .fillMaxSize()
          .then(if (messages.isNotEmpty()) Modifier.hazeSource(toastBackdrop) else Modifier),
      ) {
        content()
      }
      Box(
        modifier =
          Modifier
            .matchParentSize()
            .windowInsetsPadding(toastInsets)
            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = bottomPadding)
            .zIndex(Float.MAX_VALUE),
        contentAlignment = Alignment.BottomCenter,
      ) {
        Box(
          modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
          contentAlignment = Alignment.BottomCenter,
        ) {
          // Keep keyed entries composed even behind the visible stack. Revealing an older
          // toast must not restart its entrance animation or create another snackbar queue.
          val visibleToasts = messages.values.sortedBy { it.order }
          visibleToasts.forEachIndexed { index, presentation ->
            androidx.compose.runtime.key(presentation.toast.id) {
              val isFront = index == visibleToasts.lastIndex
              val targetDepth = visibleToasts.lastIndex - index
              var entered by remember { mutableStateOf(false) }
              LaunchedEffect(Unit) {
                withFrameNanos {}
                entered = true
              }
              val shown = entered && !presentation.exiting && targetDepth < MAX_VISIBLE_TOASTS
              val visibility by animateFloatAsState(
                targetValue = if (shown) 1f else 0f,
                animationSpec = if (reducedMotion) snap() else tween(TOAST_ANIMATION_MS, easing = FastOutSlowInEasing),
                label = "toastVisibility",
              )
              val reveal by animateFloatAsState(
                targetValue = if (shown) 1f else 0f,
                animationSpec =
                  when {
                    reducedMotion -> snap()
                    shown -> AppMotion.Spatial.Standard
                    else -> tween(TOAST_ANIMATION_MS, easing = FastOutSlowInEasing)
                  },
                label = "toastReveal",
              )
              val revealBlur by animateDpAsState(
                targetValue = if (shown || reducedMotion) 0.dp else 8.dp,
                animationSpec = if (reducedMotion) snap() else tween(TOAST_ANIMATION_MS, easing = FastOutSlowInEasing),
                label = "toastRevealBlur",
              )
              val depth by animateFloatAsState(
                targetValue = targetDepth.coerceAtMost(MAX_VISIBLE_TOASTS).toFloat(),
                animationSpec = if (reducedMotion) snap() else AppMotion.Spatial.Standard,
                label = "toastStackDepth",
              )
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .zIndex(index.toFloat())
                    .graphicsLayer {
                      val revealProgress = reveal.coerceIn(0f, 1f)
                      val stackDepth = depth.coerceIn(0f, MAX_VISIBLE_TOASTS.toFloat())
                      translationY = -stackDepth * stackPeek + (1f - revealProgress) * enterDistance
                      scaleX = (1f - stackDepth * 0.035f) * (0.97f + revealProgress * 0.03f)
                      scaleY = 0.97f + revealProgress * 0.03f
                      alpha = visibility
                    }.then(
                      if (revealBlur > 0.dp) {
                        Modifier.blur(revealBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                      } else {
                        Modifier
                      },
                    ).then(if (isFront && !presentation.exiting) Modifier else Modifier.clearAndSetSemantics {}),
                contentAlignment = Alignment.BottomCenter,
              ) {
                if (isFront) {
                  SwipeDismissibleToast(
                    onDismiss = { sink.dismiss(presentation.toast.id) },
                    onInteracting = { sink.interacting(presentation.toast.id, it) },
                  ) {
                    AppToastContent(
                      presentation.toast,
                      reducedMotion,
                      onDismiss = { sink.dismiss(presentation.toast.id) },
                      modifier = Modifier.onSizeChanged { if (it != IntSize.Zero) frontToastSize = it },
                      backdrop = toastBackdrop,
                    )
                  }
                } else {
                  // Back cards expose their surface only, never overlapping text or hidden
                  // action buttons. Every layer shares the front card's width and height.
                  ToastCardSurface(
                    message = presentation.toast,
                    modifier =
                      Modifier
                        .width(with(density) { frontToastSize.width.toDp() })
                        .height(with(density) { frontToastSize.height.toDp() }.coerceAtLeast(44.dp)),
                  ) {}
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ToastCardSurface(
  message: AppToastMessage,
  modifier: Modifier = Modifier,
  backdrop: HazeState? = null,
  content: @Composable () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val tone =
    when (message.type) {
      AppToastType.Success, AppToastType.Loading -> colors.primary
      AppToastType.Info -> colors.secondary
      AppToastType.Warning -> colors.tertiary
      AppToastType.Error -> colors.error
      AppToastType.Normal -> colors.onSurfaceVariant
    }
  val shape = AppShapeScale.largeIncreased
  val tint = lerp(colors.surfaceContainerHigh, tone, 0.06f)
  val blurStyle =
    remember(tint, colors.surface) {
      HazeBlurStyle {
        blurRadius(12.dp)
        noiseFactor(0f)
        backgroundColor(colors.surface)
        colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = 0.72f))))
        fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = 0.92f)))
      }
    }
  Box(
    modifier
      .clip(shape)
      .then(
        if (backdrop != null) {
          Modifier.hazeBlur(input = HazeInput.Sources(backdrop), style = blurStyle)
        } else {
          Modifier.background(tint.copy(alpha = 0.96f))
        },
      ).border(1.dp, colors.outlineVariant.copy(alpha = 0.38f), shape),
  ) { content() }
}

@Composable
private fun AppToastContent(
  message: AppToastMessage,
  reducedMotion: Boolean,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  backdrop: HazeState,
) {
  val colors = MaterialTheme.colorScheme
  val tone =
    when (message.type) {
      AppToastType.Success, AppToastType.Loading -> colors.primary
      AppToastType.Info -> colors.secondary
      AppToastType.Warning -> colors.tertiary
      AppToastType.Error -> colors.error
      AppToastType.Normal -> colors.onSurfaceVariant
    }
  val defaultIcon =
    when (message.type) {
      AppToastType.Success -> Icons.RoundedFilled.CheckCircle
      AppToastType.Warning -> Icons.RoundedFilled.Warning
      AppToastType.Error -> Icons.RoundedFilled.Warning
      AppToastType.Normal, AppToastType.Info, AppToastType.Loading -> Icons.RoundedFilled.Info
    }
  ToastCardSurface(message, modifier, backdrop) {
    Row(
      modifier =
        Modifier
          .animateContentSize(
            animationSpec = if (reducedMotion) snap() else AppMotion.Spatial.StandardSize,
            alignment = Alignment.Center,
          ).heightIn(min = 48.dp)
          .semantics { liveRegion = LiveRegionMode.Polite }
          .padding(horizontal = 14.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (message.type == AppToastType.Loading && message.icon == null && !reducedMotion) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = tone, strokeWidth = 2.dp)
      } else {
        when (val icon = message.icon) {
          is AppToastIcon.Symbol ->
            Icon(
              icon.value,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
              tint = tone,
            )
          is AppToastIcon.Emoji -> Text(icon.value, fontSize = 18.sp)
          null -> Icon(defaultIcon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tone)
        }
      }
      Text(
        message.text,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurface,
        maxLines = if (LocalDensity.current.fontScale > 1f) 4 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false).padding(vertical = 4.dp),
      )
      message.action?.let { action ->
        TextButton(
          onClick = {
            onDismiss()
            action.onClick()
          },
          modifier = Modifier.widthIn(max = 112.dp),
          contentPadding =
            androidx.compose.foundation.layout
              .PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
          Text(action.label, color = tone, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }
}
