/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.theme

import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.presentation.components.AppComboBox
import app.gyrolet.mpvrx.presentation.components.AppTextField
import app.gyrolet.mpvrx.ui.components.ExpressiveColorPicker
import app.gyrolet.mpvrx.ui.preferences.normalizeHexInput
import app.gyrolet.mpvrx.ui.preferences.parseThemeColor
import app.gyrolet.mpvrx.ui.preferences.toEditorHex
import kotlin.math.roundToInt
import org.koin.compose.koinInject

/**
 * A process-local draft for the browser and player windows. It never modifies preferences during
 * preview, survives ordinary navigation/rotation, and disappears on process death. Only explicit
 * Save writes the existing theme collection; Cancel simply forgets the draft.
 */
internal data class VisualThemeDraft(
  val startingTheme: CustomThemeDefinition,
  val editedTheme: CustomThemeDefinition?,
  val definition: CustomThemeDefinition = startingTheme,
) {
  fun edit(role: ThemeColorRole, dark: Boolean, color: Color): VisualThemeDraft =
    copy(definition = definition.editVisualRole(role, dark, color))

  fun reset(role: ThemeColorRole, dark: Boolean): VisualThemeDraft =
    copy(definition = definition.resetVisualRole(role, dark, startingTheme))

  /** Merge into the current collection without replacing unrelated or concurrently edited themes. */
  fun savedThemes(current: List<CustomThemeDefinition>): List<CustomThemeDefinition>? {
    val original = editedTheme
    if (original != null && current.count { it == original } != 1) return null
    if (current.any { it != original && it.name.equals(definition.name, ignoreCase = true) }) return null
    return if (original == null) current + definition else current.map { if (it == original) definition else it }
  }
}

internal object VisualThemeSession {
  var draft by mutableStateOf<VisualThemeDraft?>(null)
    private set

  fun start(definition: CustomThemeDefinition, editedTheme: CustomThemeDefinition?) {
    if (draft == null) draft = VisualThemeDraft(definition, editedTheme)
  }

  fun edit(role: ThemeColorRole, dark: Boolean, color: Color) {
    draft = draft?.edit(role, dark, color)
  }

  fun reset(role: ThemeColorRole, dark: Boolean) {
    draft = draft?.reset(role, dark)
  }

  fun cancel() {
    draft = null
  }

  fun save(preferences: AppearancePreferences): Boolean {
    val pending = draft ?: return false
    val current = CustomThemeDefinition.parseCollection(preferences.customTheme.get())
    val merged = pending.savedThemes(current) ?: return false
    preferences.customTheme.set(CustomThemeDefinition.serializeCollection(merged))
    preferences.selectedCustomThemeName.set(pending.definition.name)
    draft = null
    return true
  }
}

private val baseRoles = setOf(ThemeColorRole.Primary, ThemeColorRole.Secondary, ThemeColorRole.Tertiary)

internal fun CustomThemeDefinition.editVisualRole(
  role: ThemeColorRole,
  dark: Boolean,
  color: Color,
): CustomThemeDefinition {
  // Match the advanced editor: palette edits alter the owning seed and clear its exact override.
  if (role in baseRoles) {
    val definition =
      when (role) {
        ThemeColorRole.Primary -> if (dark) copy(primaryDark = color) else copy(primaryLight = color)
        ThemeColorRole.Secondary -> if (dark) copy(secondaryDark = color) else copy(secondaryLight = color)
        ThemeColorRole.Tertiary -> if (dark) copy(tertiaryDark = color) else copy(tertiaryLight = color)
        else -> this
      }
    return definition.withVisualOverride(role, dark, null)
  }
  return withVisualOverride(role, dark, color)
}

private fun CustomThemeDefinition.withVisualOverride(
  role: ThemeColorRole,
  dark: Boolean,
  color: Color?,
): CustomThemeDefinition {
  val overrides = (if (dark) darkOverrides else lightOverrides).toMutableMap()
  if (color == null) overrides.remove(role) else overrides[role] = color
  return if (dark) copy(darkOverrides = overrides) else copy(lightOverrides = overrides)
}

internal fun CustomThemeDefinition.resetVisualRole(
  role: ThemeColorRole,
  dark: Boolean,
  start: CustomThemeDefinition,
): CustomThemeDefinition {
  if (role !in baseRoles) return withVisualOverride(role, dark, null)
  val initial =
    when (role) {
      ThemeColorRole.Primary -> if (dark) start.primaryDark else start.primaryLight
      ThemeColorRole.Secondary -> if (dark) start.secondaryDark else start.secondaryLight
      ThemeColorRole.Tertiary -> if (dark) start.tertiaryDark else start.tertiaryLight
      else -> return this
    }
  val exact = (if (dark) start.darkOverrides else start.lightOverrides)[role]
  return editVisualRole(role, dark, initial).withVisualOverride(role, dark, exact)
}

/** Each activity/popup/sheet owns a registry, so a covered activity cannot steal a modal's hit. */
internal data class VisualThemeTarget(
  val bounds: Rect,
  val roles: List<ThemeColorRole>,
  val dark: Boolean,
)

internal fun visualTargetsAt(
  targets: Collection<VisualThemeTarget>,
  point: Offset,
  viewport: Rect,
): List<VisualThemeTarget> {
  val hits =
    targets
      .filter { target ->
        val bounds = target.bounds
        !bounds.isEmpty && bounds.width.isFinite() && bounds.height.isFinite() &&
          point.x >= bounds.left && point.x < bounds.right &&
          point.y >= bounds.top && point.y < bounds.bottom
      }.sortedBy { it.bounds.width * it.bounds.height }
  val smallest = hits.firstOrNull() ?: return emptyList()
  // Include a nearby tile/label parent for related fill and text roles, not an entire screen,
  // panel or arbitrary unrelated palette. The smallest actual target always wins.
  val maximumRelatedArea =
    minOf(
      smallest.bounds.width * smallest.bounds.height * 12f,
      viewport.width * viewport.height * 0.45f,
    )
  return hits.filterIndexed { index, target ->
    index == 0 || target.bounds.width * target.bounds.height <= maximumRelatedArea
  }
}

private class VisualThemeRegistry(val hostView: View) {
  val entries = mutableStateMapOf<Any, VisualThemeTarget>()

  fun update(token: Any, target: VisualThemeTarget) {
    if (entries[token] != target) entries[token] = target
  }
}

internal val LocalVisualThemeHostEnabled = staticCompositionLocalOf { false }
internal val LocalVisualThemeDarkMode = staticCompositionLocalOf { false }
private val LocalVisualThemeRegistry = staticCompositionLocalOf<VisualThemeRegistry?> { null }

/**
 * Register actual semantic paint roles, not pixel colors. Outside a visual editing session this
 * returns the original modifier and allocates no registry or positioning callback.
 */
@Composable
fun Modifier.themeTarget(vararg roles: ThemeColorRole): Modifier {
  val registry = LocalVisualThemeRegistry.current ?: return this
  // A platform popup/raw Dialog has its own coordinate space. Only a host rendered in that
  // window can select it; never let an inherited registry map its local bounds onto the activity.
  if (LocalView.current.rootView !== registry.hostView.rootView) return this
  val dark = LocalVisualThemeDarkMode.current
  val token = remember(registry) { Any() }
  val currentRoles = roles.distinct()
  val latestRoles by rememberUpdatedState(currentRoles)
  val latestDark by rememberUpdatedState(dark)
  DisposableEffect(registry, token) {
    onDispose { registry.entries.remove(token) }
  }
  // A selected control may change its roles without changing position.
  SideEffect {
    registry.entries[token]?.let { entry ->
      registry.update(token, entry.copy(roles = currentRoles, dark = dark))
    }
  }
  return onGloballyPositioned { coordinates ->
    registry.update(token, VisualThemeTarget(coordinates.boundsInWindow(), latestRoles, latestDark))
  }
}

// The handle's absoluteOffset and hit testing both measure x from the physical left edge.
internal val visualThemeOverlayAlignment = AbsoluteAlignment.TopLeft

/**
 * Wrap an app-owned Compose window (root activity or shared modal). The content hierarchy stays
 * identical when activating/cancelling the editor, avoiding remounts of the browser or player.
 */
@Composable
internal fun VisualThemeEditorHost(content: @Composable () -> Unit) {
  if (!LocalVisualThemeHostEnabled.current) {
    content()
    return
  }
  val active = VisualThemeSession.draft != null
  val view = LocalView.current
  val registry = remember(view) { VisualThemeRegistry(view) }
  var hostBounds by remember { mutableStateOf(Rect.Zero) }
  Box(
    modifier = if (active) Modifier.onGloballyPositioned { hostBounds = it.boundsInWindow() } else Modifier,
  ) {
    CompositionLocalProvider(LocalVisualThemeRegistry provides registry.takeIf { active }) {
      content()
    }
    if (active) {
      Box(Modifier.matchParentSize(), contentAlignment = visualThemeOverlayAlignment) {
        VisualThemeTargetOverlay(registry, hostBounds)
      }
    }
  }
}

@Composable
private fun VisualThemeTargetOverlay(
  registry: VisualThemeRegistry,
  hostBounds: Rect,
) {
  val density = LocalDensity.current
  val configuration = LocalConfiguration.current
  val diameter = 48.dp
  val diameterPx = with(density) { diameter.toPx() }
  // Keep the editor out of PiP and tiny transient windows.
  if (configuration.screenWidthDp < 220 || configuration.screenHeightDp < 180) return
  if (hostBounds.width < diameterPx * 2 || hostBounds.height < diameterPx * 2) return
  val safeDrawing = WindowInsets.safeDrawing
  val layoutDirection = LocalLayoutDirection.current
  val margin = with(density) { 12.dp.toPx() }
  val rangeX = (hostBounds.width - diameterPx).coerceAtLeast(0f)
  val rangeY = (hostBounds.height - diameterPx).coerceAtLeast(0f)
  val minX = (safeDrawing.getLeft(density, layoutDirection) - hostBounds.left).coerceIn(0f, rangeX)
  val minY = (safeDrawing.getTop(density) - hostBounds.top).coerceIn(0f, rangeY)
  val maxX = (rangeX - safeDrawing.getRight(density, layoutDirection)).coerceIn(minX, rangeX)
  val maxY = (rangeY - safeDrawing.getBottom(density)).coerceIn(minY, rangeY)
  val limits = Rect(minX, minY, maxX, maxY)
  val default = Offset((maxX - margin).coerceAtLeast(minX), (maxY * 0.28f).coerceAtLeast(minY))
  var requestedPosition by remember { mutableStateOf<Offset?>(null) }
  val position = (requestedPosition ?: default).clampIn(limits)
  val latestPosition by rememberUpdatedState(position)
  val latestLimits by rememberUpdatedState(limits)
  val aim = hostBounds.topLeft + position + Offset(diameterPx / 2f, diameterPx / 2f)
  val hits = visualTargetsAt(registry.entries.values, aim, hostBounds)
  val dark = LocalVisualThemeDarkMode.current
  var pickerTargets by remember { mutableStateOf<List<VisualThemeTarget>?>(null) }
  val targetDescription = stringResource(R.string.theme_visual_target_description)
  val outline = hits.firstOrNull()?.bounds?.translate(-hostBounds.left, -hostBounds.top)
  if (outline != null) {
    Canvas(Modifier.fillMaxSize()) {
      drawRect(
        color = Color.Black,
        topLeft = outline.topLeft,
        size = outline.size,
        style = Stroke(width = 4.dp.toPx()),
      )
      drawRect(
        color = Color.White,
        topLeft = outline.topLeft,
        size = outline.size,
        style = Stroke(width = 2.dp.toPx()),
      )
    }
  }
  Surface(
    modifier =
      Modifier
        .absoluteOffset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
        .size(diameter)
        .pointerInput(Unit) {
          detectDragGestures { change, drag ->
            // Consume only a drag that began on the floating handle, never other player gestures.
            change.consume()
            requestedPosition = ((requestedPosition ?: latestPosition) + drag).clampIn(latestLimits)
          }
        }.clickable(role = Role.Button, onClickLabel = targetDescription) { pickerTargets = hits }
        .semantics { contentDescription = targetDescription },
    shape = CircleShape,
    color = Color(0xFF202124),
    contentColor = Color.White,
    border = BorderStroke(2.dp, Color.White),
    shadowElevation = 6.dp,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Canvas(Modifier.size(26.dp)) {
        val stroke = 1.8.dp.toPx()
        drawCircle(Color.White, radius = size.minDimension * 0.32f, style = Stroke(stroke))
        drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height * 0.30f), stroke)
        drawLine(Color.White, Offset(center.x, size.height * 0.70f), Offset(center.x, size.height), stroke)
        drawLine(Color.White, Offset(0f, center.y), Offset(size.width * 0.30f, center.y), stroke)
        drawLine(Color.White, Offset(size.width * 0.70f, center.y), Offset(size.width, center.y), stroke)
      }
    }
  }
  pickerTargets?.let { targets ->
    VisualThemePicker(
      targets = targets,
      hostDark = dark,
      onClose = { pickerTargets = null },
    )
  }
}

internal fun Offset.clampIn(limits: Rect): Offset =
  Offset(x.coerceIn(limits.left, limits.right), y.coerceIn(limits.top, limits.bottom))

private data class VisualRoleChoice(
  val role: ThemeColorRole,
  val dark: Boolean,
)

@Composable
private fun VisualThemePicker(
  targets: List<VisualThemeTarget>,
  hostDark: Boolean,
  onClose: () -> Unit,
) {
  val preferences = koinInject<AppearancePreferences>()
  val mapped = remember(targets) {
    targets.flatMap { target -> target.roles.map { role -> VisualRoleChoice(role, target.dark) } }
      .distinctBy { it.role }
  }
  val allChoices = remember(mapped, hostDark) {
    mapped + ThemeColorRole.entries.filterNot { role -> mapped.any { it.role == role } }
      .map { role -> VisualRoleChoice(role, hostDark) }
  }
  var showAllRoles by remember { mutableStateOf(mapped.isEmpty()) }
  val choices = if (showAllRoles) allChoices else mapped
  var choice by remember { mutableStateOf(choices.first()) }
  var dark by remember { mutableStateOf(choice.dark) }
  var conflict by remember { mutableStateOf(false) }
  val draft = VisualThemeSession.draft ?: return
  val role = choice.role
  val overrides = if (dark) draft.definition.darkOverrides else draft.definition.lightOverrides
  val editScheme = if (dark) draft.definition.darkColorScheme() else draft.definition.lightColorScheme()
  val color = effectiveThemeRoleColor(role, editScheme, overrides)
  // Keep partially typed hex local. A valid value updates the live in-memory palette.
  var partialHex by remember(role, dark) { mutableStateOf<String?>(null) }
  val displayedHex = partialHex ?: color.toEditorHex()
  val invalid = parseThemeColor(displayedHex) == null
  val configuration = LocalConfiguration.current

  Dialog(onDismissRequest = onClose) {
    CompositionLocalProvider(LocalVisualThemeRegistry provides null, LocalVisualThemeHostEnabled provides false) {
      Surface(
        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Column(
          modifier =
            Modifier
              .heightIn(max = (configuration.screenHeightDp.dp - 48.dp).coerceAtLeast(120.dp))
              .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(stringResource(R.string.theme_visual_edit), style = MaterialTheme.typography.titleLarge)
            Text(
              stringResource(R.string.theme_visual_pick_target),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              stringResource(if (mapped.isEmpty()) R.string.theme_visual_no_target else R.string.theme_visual_target_found),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodySmall,
            )
            if (mapped.isNotEmpty()) {
              TextButton(
                onClick = {
                  showAllRoles = !showAllRoles
                  if (!showAllRoles && choice !in mapped) {
                    choice = mapped.first()
                    dark = choice.dark
                    partialHex = null
                  }
                },
              ) {
                Text(
                  stringResource(
                    if (showAllRoles) R.string.theme_visual_target_found else R.string.theme_visual_all_roles,
                  ),
                )
              }
            }
            AppComboBox(
              options = choices,
              selected = choice,
              onSelect = {
                choice = it
                dark = it.dark
                partialHex = null
              },
              optionLabel = { stringResource(it.role.titleRes) },
              modifier = Modifier.fillMaxWidth(),
              label = stringResource(R.string.theme_visual_role),
            )
            AppComboBox(
              options = listOf(false, true),
              selected = dark,
              onSelect = { dark = it; partialHex = null },
              optionLabel = { stringResource(if (it) R.string.theme_visual_dark else R.string.theme_visual_light) },
              modifier = Modifier.fillMaxWidth(),
            )
            if (role !in baseRoles && role !in overrides) {
              Text(
                stringResource(R.string.pref_appearance_custom_theme_automatic),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            key(role, dark) {
              AppTextField(
                value = displayedHex,
                onValueChange = { value ->
                  val hex = normalizeHexInput(value)
                  partialHex = hex
                  parseThemeColor(hex)?.let { VisualThemeSession.edit(role, dark, it) }
                },
                label = { Text(stringResource(role.titleRes)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = invalid,
                supportingText =
                  if (invalid) ({ Text(stringResource(R.string.pref_appearance_custom_theme_hex_invalid)) }) else null,
              )
              // Color picker supports the full Android ARGB palette; changes update the draft only.
              ExpressiveColorPicker(
                color = color.toArgb(),
                onColorChange = {
                  partialHex = null
                  VisualThemeSession.edit(role, dark, Color(it))
                },
                showAlpha = true,
                wheelMaxSize = 180.dp,
              )
            }
            TextButton(onClick = {
              partialHex = null
              VisualThemeSession.reset(role, dark)
            }) {
              Text(stringResource(if (role in baseRoles) R.string.theme_visual_reset_base else R.string.theme_visual_reset_auto))
            }
            if (conflict) {
              Text(stringResource(R.string.theme_visual_conflict), color = MaterialTheme.colorScheme.error)
            }
          }
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            TextButton(onClick = onClose) {
              Text(stringResource(R.string.ui_close))
            }
            TextButton(onClick = { VisualThemeSession.cancel(); onClose() }) {
              Text(stringResource(R.string.theme_visual_cancel))
            }
            TextButton(
              enabled = !invalid,
              onClick = {
                if (VisualThemeSession.save(preferences)) onClose() else conflict = true
              },
            ) {
              Text(stringResource(R.string.theme_visual_save))
            }
          }
        }
      }
    }
  }
}
