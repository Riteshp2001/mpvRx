/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.rememberNavBackStack
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.SecureFolderPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusGroup
import app.gyrolet.mpvrx.ui.player.controls.components.tvFocusHighlight
import app.gyrolet.mpvrx.ui.remote.RemoteControlScreen
import app.gyrolet.mpvrx.ui.securefolder.SecureFolderSettingsScreen
import app.gyrolet.mpvrx.ui.sync.DeviceSyncScreen
import app.gyrolet.mpvrx.ui.theme.AppConnectedShapeTokens
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import app.gyrolet.mpvrx.ui.theme.ConnectedLayout
import app.gyrolet.mpvrx.ui.theme.LocalEmphasizedTypography
import app.gyrolet.mpvrx.ui.theme.rememberConnectedShape
import app.gyrolet.mpvrx.ui.tv.TvFocusMemory
import app.gyrolet.mpvrx.ui.tv.isTelevision
import app.gyrolet.mpvrx.ui.tv.tryRequestFocus
import app.gyrolet.mpvrx.ui.tv.tvContentFocus
import app.gyrolet.mpvrx.ui.tv.tvFocusMemory
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow
import app.gyrolet.mpvrx.ui.utils.LocalTwoPaneSettings
import app.gyrolet.mpvrx.ui.utils.ScreenNavDisplay
import app.gyrolet.mpvrx.ui.utils.navigateTo
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Immutable
private data class SettingsDestination(
  val title: String,
  val summary: String,
  val icon: AppIcon,
  val screen: Screen,
  val experimental: Boolean = false,
)

@Immutable
private data class SettingsSection(
  val title: String,
  val tint: Color,
  val iconContainerColor: Color,
  val items: List<SettingsDestination>,
)

@Serializable
object PreferencesScreen : ScrollableSettingsScreen {
  @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val colorScheme = MaterialTheme.colorScheme
    // One fixed corner for every category tile: randomly reshaped icons made the
    // root list look missarranged and changed shape on every visit.
    val iconShape = SettingsLayout.iconShape
    val television = isTelevision()
    val sections =
      settingsSections().mapNotNull { section ->
        val items = section.items.filter { !television || TvSettingsPolicy.supportsScreen(it.screen) }
        section.copy(items = items).takeIf { items.isNotEmpty() }
      }

    val configuration = LocalConfiguration.current
    val useTwoPane = television || configuration.screenWidthDp >= 600
    val categoryPaneFraction = if (!television && configuration.screenWidthDp < 840) 0.5f else 0.4f

    if (useTwoPane) {
      @Suppress("UNCHECKED_CAST")
      val detailBackstack = rememberNavBackStack(AppearancePreferencesScreen) as NavBackStack<Screen>
      val selectedScreen = detailBackstack.first()
      val categoryFocusRequester = remember { FocusRequester() }
      var detailFocusRequested by remember { mutableIntStateOf(0) }
      var detailPaneFocused by remember { mutableStateOf(false) }
      var detailPaneActivated by remember { mutableStateOf(false) }
      BackHandler(enabled = television && detailPaneFocused && detailBackstack.size == 1) {
        if (!TvFocusMemory.restore(PreferencesScreen)) categoryFocusRequester.tryRequestFocus()
      }
      Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(categoryPaneFraction).tvFocusGroup()) {
          SettingsPane(
            sections = sections,
            iconShape = iconShape,
            selectedScreen = selectedScreen,
            modifier = Modifier.focusRequester(categoryFocusRequester),
            onScreenSelected = { screen ->
              if (screen != selectedScreen || (television && detailBackstack.size > 1)) {
                // Replace the category atomically without ever exposing an empty stack.
                Snapshot.withMutableSnapshot {
                  detailBackstack[0] = screen
                  while (detailBackstack.size > 1) detailBackstack.removeAt(detailBackstack.lastIndex)
                }
              }
              if (television) {
                detailPaneActivated = true
                detailFocusRequested++
              }
            },
          )
        }
        VerticalDivider(
          modifier = Modifier.fillMaxHeight(),
          color = colorScheme.outlineVariant.copy(alpha = 0.5f),
          thickness = 1.dp,
        )
        Box(
          modifier =
            Modifier
              .weight(1f - categoryPaneFraction)
              .onFocusChanged { focus ->
                detailPaneFocused = focus.hasFocus
                if (focus.hasFocus) detailPaneActivated = true
              }.tvFocusGroup(),
        ) {
          CompositionLocalProvider(
            LocalBackStack provides detailBackstack,
            LocalTwoPaneSettings provides true,
          ) {
            ScreenNavDisplay(
              backStack = detailBackstack,
              modifier = Modifier.fillMaxSize(),
              opaqueBackground = true,
              tvAutoFocus = !television || detailPaneActivated,
              tvFocusRequestKey = detailFocusRequested,
            ) { screen ->
              CompositionLocalProvider(LocalShowSettingsBackArrow provides (screen != selectedScreen)) {
                screen.Content()
              }
            }
          }
        }
      }
    } else {
      SettingsPane(
        sections = sections,
        iconShape = iconShape,
        selectedScreen = null,
        onScreenSelected = { backstack.navigateTo(it) },
      )
    }
  }

  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  private fun SettingsPane(
    sections: List<SettingsSection>,
    iconShape: Shape,
    selectedScreen: Screen?,
    onScreenSelected: (Screen) -> Unit,
    modifier: Modifier = Modifier,
  ) {
    val backstack = LocalBackStack.current
    val colorScheme = MaterialTheme.colorScheme
    val emphasizedTypography = LocalEmphasizedTypography.current

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(R.string.pref_preferences),
              style = emphasizedTypography.titleLarge,
            )
          },
          navigationIcon = {
            IconButton(onClick = { backstack.popSafely() }) {
              Icon(
                Icons.RoundedFilled.ArrowBack,
                contentDescription = stringResource(R.string.back),
                tint = colorScheme.secondary,
              )
            }
          },
        )
      },
    ) { padding ->
      LazyColumn(
        modifier =
          modifier
            .fillMaxSize()
            .tvContentFocus()
            .settingsScaffoldPadding(padding),
        contentPadding = settingsContentPadding(PaddingValues(bottom = 28.dp)),
      ) {
        item {
          SettingsSearchEntry(
            onClick = { backstack.navigateTo(SettingsSearchScreen) },
            modifier =
              Modifier
                .padding(
                  start = SettingsLayout.horizontalMargin,
                  end = SettingsLayout.horizontalMargin,
                  top = 8.dp,
                  bottom = 4.dp,
                ).tvFocusMemory("settings-search"),
          )
        }

        itemsIndexed(sections, key = { _, section -> section.title }) { index, section ->
          SettingsSectionBlock(
            section = section,
            iconShape = iconShape,
            selectedScreen = selectedScreen,
            isFirst = index == 0,
            onItemClick = { destination -> onScreenSelected(destination.screen) },
          )
        }
      }
    }
  }

  @Composable
  private fun settingsSections(): List<SettingsSection> {
    val colorScheme = MaterialTheme.colorScheme
    val television = isTelevision()
    val secureFolderPreferences = koinInject<SecureFolderPreferences>()
    val isSecureFolderEntryHidden by secureFolderPreferences.isEntryPointHidden.collectAsState()
    return listOfNotNull(
      SettingsSection(
        title = stringResource(R.string.pref_section_appearance),
        tint = colorScheme.onPrimaryContainer,
        iconContainerColor = colorScheme.primaryContainer,
        items =
          listOf(
            SettingsDestination(
              title = stringResource(R.string.pref_appearance_title),
              summary = stringResource(R.string.pref_appearance_summary),
              icon = Icons.RoundedFilled.Palette,
              screen = AppearancePreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_appearance_category_liquid_glass),
              summary =
                listOf(
                  stringResource(R.string.pref_liquid_glass_optics),
                  stringResource(R.string.pref_liquid_glass_colors),
                  stringResource(R.string.pref_liquid_glass_highlights),
                ).joinToString(", "),
              icon = Icons.RoundedFilled.BlurOn,
              screen = LiquidGlassPreferencesScreen,
              experimental = true,
            ),
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.pref_section_playback),
        tint = colorScheme.onSecondaryContainer,
        iconContainerColor = colorScheme.secondaryContainer,
        items =
          listOf(
            SettingsDestination(
              title = stringResource(R.string.pref_player),
              summary =
                listOf(
                  stringResource(R.string.pref_section_general),
                  stringResource(R.string.pref_player_seeking_title),
                  stringResource(R.string.pref_section_display_controls),
                  stringResource(R.string.pref_screenshots_section),
                ).joinToString(", "),
              icon = Icons.RoundedFilled.Slideshow,
              screen = PlayerPreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_audio),
              summary = stringResource(R.string.pref_audio_summary),
              icon = Icons.RoundedFilled.Audiotrack,
              screen = AudioPreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_subtitles),
              summary = stringResource(R.string.pref_subtitles_summary),
              icon = Icons.RoundedFilled.Subtitles,
              screen = SubtitlesPreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_decoder),
              summary = stringResource(R.string.pref_decoder_summary),
              icon = Icons.RoundedFilled.DeveloperBoard,
              screen = DecoderPreferencesScreen,
            ),
          ),
      ),
      SettingsSection(
        title =
          stringResource(
            if (television) R.string.pref_section_display_controls else R.string.pref_section_gestures_controls,
          ),
        tint = colorScheme.onTertiaryContainer,
        iconContainerColor = colorScheme.tertiaryContainer,
        items =
          listOf(
            SettingsDestination(
              title =
                stringResource(
                  if (television) R.string.pref_section_display_controls else R.string.pref_layout_title,
                ),
              summary =
                stringResource(
                  if (television) R.string.pref_persistent_status_summary else R.string.pref_layout_summary,
                ),
              icon = Icons.RoundedFilled.GridView,
              screen = PlayerControlsPreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_gesture),
              summary = stringResource(R.string.pref_gesture_summary),
              icon = Icons.RoundedFilled.Gesture,
              screen = GesturePreferencesScreen,
            ),
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.pref_section_storage),
        tint = colorScheme.onPrimaryContainer,
        iconContainerColor = colorScheme.primaryContainer,
        items =
          listOfNotNull(
            SettingsDestination(
              title = stringResource(R.string.pref_folders_title),
              summary = stringResource(R.string.pref_folders_summary),
              icon = Icons.RoundedFilled.Folder,
              screen = FoldersPreferencesScreen,
            ),
            if (!isSecureFolderEntryHidden) {
              SettingsDestination(
                title = stringResource(R.string.secure_folder_settings_title),
                summary = stringResource(R.string.secure_folder_settings_summary),
                icon = Icons.RoundedFilled.Lock,
                screen = SecureFolderSettingsScreen,
              )
            } else {
              null
            },
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.ui_network),
        tint = colorScheme.onSecondaryContainer,
        iconContainerColor = colorScheme.secondaryContainer,
        items =
          listOfNotNull(
            if (app.gyrolet.mpvrx.BuildConfig.ENABLE_YTDLP || !app.gyrolet.mpvrx.BuildConfig.IS_PLAY_STORE_BUILD) {
              SettingsDestination(
                title = stringResource(R.string.ui_network),
                summary = stringResource(R.string.pref_network_summary),
                icon = Icons.RoundedFilled.Language,
                screen = NetworkConfigurationPreferencesScreen,
              )
            } else {
              null
            },
            SettingsDestination(
              title = stringResource(R.string.pref_media_servers_title),
              summary = stringResource(R.string.pref_media_servers_summary),
              icon = Icons.RoundedFilled.BringYourOwnIp,
              screen = MediaServersPreferencesScreen,
            ),
            SettingsDestination(
              title =
                stringResource(
                  if (television) R.string.remote_settings_title_tv else R.string.remote_settings_title_phone,
                ),
              summary =
                stringResource(
                  if (television) R.string.remote_settings_summary_tv else R.string.remote_settings_summary_phone,
                ),
              icon = Icons.RoundedFilled.Tv,
              screen = RemoteControlScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.sync_settings_title),
              summary = stringResource(R.string.sync_settings_summary),
              icon = Icons.RoundedFilled.Sync,
              screen = DeviceSyncScreen,
            ),
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.pref_section_ai),
        tint = colorScheme.onTertiaryContainer,
        iconContainerColor = colorScheme.tertiaryContainer,
        items =
          listOf(
            SettingsDestination(
              title = stringResource(R.string.pref_section_ai_title),
              summary =
                stringResource(
                  if (app.gyrolet.mpvrx.BuildConfig.IS_PLAY_STORE_BUILD) R.string.tiny_offline_subtitles_lyrics else R.string.pref_section_ai_summary,
                ),
              icon = Icons.RoundedFilled.AutoAwesome,
              screen = AiIntegrationScreen,
            ),
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.pref_section_advanced),
        tint = colorScheme.onPrimaryContainer,
        iconContainerColor = colorScheme.primaryContainer,
        items =
          listOf(
            SettingsDestination(
              title = stringResource(R.string.pref_advanced),
              summary =
                listOf(
                  stringResource(R.string.pref_section_app_language),
                  stringResource(R.string.pref_section_backup_restore),
                  stringResource(R.string.pref_section_mpv_config),
                ).joinToString(", "),
              icon = Icons.Alternatives.AdvancedSettings,
              screen = AdvancedPreferencesScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_codecs_title),
              summary = stringResource(R.string.pref_codecs_summary),
              icon = Icons.RoundedFilled.Memory,
              screen = CodecCapabilitiesScreen,
            ),
          ),
      ),
      SettingsSection(
        title = stringResource(R.string.pref_section_about),
        tint = colorScheme.onTertiaryContainer,
        iconContainerColor = colorScheme.tertiaryContainer,
        items =
          listOf(
            SettingsDestination(
              title = stringResource(R.string.pref_about_title),
              summary = stringResource(R.string.pref_about_summary),
              icon = Icons.RoundedFilled.Info,
              screen = AboutScreen,
            ),
            SettingsDestination(
              title = stringResource(R.string.pref_hall_of_fame_title),
              summary = stringResource(R.string.pref_hall_of_fame_summary),
              icon = Icons.RoundedFilled.Star,
              screen = HallOfFameScreen,
            ),
          ),
      ),
    )
  }
}

@Composable
private fun SettingsSearchEntry(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .tvFocusHighlight(MaterialTheme.shapes.extraExtraLarge, focusedScale = 1.02f)
        .clip(MaterialTheme.shapes.extraExtraLarge)
        .clickable(onClick = onClick),
    shape = MaterialTheme.shapes.extraExtraLarge,
    color = MaterialTheme.colorScheme.primaryContainer,
    tonalElevation = 1.dp,
    shadowElevation = 1.dp,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = SettingsLayout.rowHorizontalPadding, vertical = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.RoundedFilled.Search,
        contentDescription = null,
        modifier = Modifier.size(28.dp),
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.settings_search_hint),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      Icon(
        imageVector = Icons.RoundedFilled.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
      )
    }
  }
}

@Composable
private fun SettingsSectionBlock(
  section: SettingsSection,
  iconShape: Shape,
  selectedScreen: Screen?,
  isFirst: Boolean,
  onItemClick: (SettingsDestination) -> Unit,
) {
  val emphasizedTypography = LocalEmphasizedTypography.current

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .padding(
          top = if (isFirst) 12.dp else SettingsLayout.sectionHeaderTop,
          bottom = SettingsLayout.cardVerticalPadding,
        ),
  ) {
    // Same header treatment as PreferenceSectionHeader on category pages: the accent
    // bar starts on the page margin, so headers and the cards below them line up.
    Row(
      modifier = Modifier.padding(horizontal = SettingsLayout.horizontalMargin),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        modifier = Modifier.width(5.dp).height(20.dp),
        color = MaterialTheme.colorScheme.primary,
        shape = AppShapeScale.full,
        content = {},
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
        text = section.title,
        modifier = Modifier.semantics { heading() },
        style = emphasizedTypography.titleLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    Spacer(modifier = Modifier.height(SettingsLayout.sectionHeaderBottom))

    SettingsDestinationGroup(
      section = section,
      iconShape = iconShape,
      selectedScreen = selectedScreen,
      onItemClick = onItemClick,
      modifier = Modifier.padding(horizontal = SettingsLayout.horizontalMargin),
    )
  }
}

@Composable
private fun SettingsDestinationGroup(
  section: SettingsSection,
  iconShape: Shape,
  selectedScreen: Screen?,
  onItemClick: (SettingsDestination) -> Unit,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    // Keep phones legible; spacious settings panes can show connected 2-column bento tiles.
    val columns = if (maxWidth >= 560.dp && section.items.size >= 3) 2 else 1
    Column(verticalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
      section.items.chunked(columns).forEachIndexed { rowIndex, rowItems ->
        if (columns == 1) {
          val item = rowItems.first()
          SettingsDestinationRow(
            item = item,
            index = rowIndex,
            itemCount = section.items.size,
            tint = section.tint,
            iconContainerColor = section.iconContainerColor,
            iconShape = iconShape,
            isSelected = selectedScreen == item.screen,
            onClick = { onItemClick(item) },
          )
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(AppConnectedShapeTokens.spacing)) {
            rowItems.forEachIndexed { columnIndex, item ->
              SettingsDestinationRow(
                item = item,
                index = rowIndex * columns + columnIndex,
                itemCount = section.items.size,
                tint = section.tint,
                iconContainerColor = section.iconContainerColor,
                iconShape = iconShape,
                isSelected = selectedScreen == item.screen,
                onClick = { onItemClick(item) },
                modifier = Modifier.weight(1f),
                layout = ConnectedLayout.Grid,
                columns = columns,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsDestinationRow(
  item: SettingsDestination,
  index: Int,
  itemCount: Int,
  tint: Color,
  iconContainerColor: Color,
  iconShape: Shape,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  layout: ConnectedLayout = ConnectedLayout.Vertical,
  columns: Int = 1,
) {
  val shape =
    rememberConnectedShape(
      index = index,
      itemCount = itemCount,
      layout = layout,
      columns = columns,
    )
  val containerColor =
    if (isSelected) {
      MaterialTheme.colorScheme.secondaryContainer
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    }
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .tvFocusMemory(item.screen)
        .tvFocusHighlight(shape, focusedScale = 1.01f)
        .clip(shape)
        .semantics { selected = isSelected }
        .clickable(onClick = onClick),
    shape = shape,
    color = containerColor,
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth().padding(
          horizontal = SettingsLayout.rowHorizontalPadding,
          vertical = SettingsLayout.rowVerticalPadding,
        ),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = if (isSelected) AppShapeScale.full else iconShape,
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else iconContainerColor,
      ) {
        Box(
          modifier = Modifier.size(48.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = item.icon,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else tint,
          )
        }
      }

      Spacer(modifier = Modifier.width(14.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = item.title,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color =
              if (isSelected) {
                MaterialTheme.colorScheme.onSecondaryContainer
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            maxLines = if (LocalDensity.current.fontScale > 1f) 4 else 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (item.experimental) {
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = AppShapeScale.full,
            ) {
              Text(
                text = stringResource(R.string.pref_experimental_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }
        Text(
          text = item.summary,
          style = MaterialTheme.typography.bodyMedium,
          color =
            if (isSelected) {
              MaterialTheme.colorScheme.onSecondaryContainer
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          maxLines = if (LocalDensity.current.fontScale > 1f) 4 else 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Spacer(modifier = Modifier.width(10.dp))

      Icon(
        imageVector = Icons.RoundedFilled.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
