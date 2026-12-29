/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.components

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.database.repository.NetworkStreamEntryRepository
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.YtdlPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.AppAlertDialog
import app.gyrolet.mpvrx.presentation.components.AppDialogTextButton
import app.gyrolet.mpvrx.ui.player.ytdlp.YtdlpInstallProgressDialog
import app.gyrolet.mpvrx.ui.player.ytdlp.YtdlpInstallPromptDialog
import app.gyrolet.mpvrx.ui.player.ytdlp.YtdlpManager
import app.gyrolet.mpvrx.utils.clipboard.ClipboardLinkDetector
import app.gyrolet.mpvrx.utils.media.MediaInfoParser
import app.gyrolet.mpvrx.utils.media.MediaUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * On launch, if the clipboard holds a single stream link the player can open directly, offer to
 * play it. Reads the clipboard once per app start, after the screen is resumed (Android 10+ only
 * allows clipboard access to the focused app), and never offers the same link twice.
 */
@Composable
fun ClipboardLinkPromptHost(
  onOpenNetworkSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val browserPreferences = koinInject<BrowserPreferences>()
  val ytdlPreferences = koinInject<YtdlPreferences>()
  val streamEntryRepository = koinInject<NetworkStreamEntryRepository>()
  val coroutineScope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current

  val suggestClipboardLinks by browserPreferences.suggestClipboardLinks.collectAsState()
  val lastOfferedClipboardLink by browserPreferences.lastOfferedClipboardLink.collectAsState()

  var offeredUrl by remember { mutableStateOf<String?>(null) }
  var pendingYtdlpUrl by remember { mutableStateOf<String?>(null) }
  var showYtdlpInstallPrompt by remember { mutableStateOf(false) }
  var showYtdlpInstallProgress by remember { mutableStateOf(false) }
  var ytdlpInstallLastLog by remember { mutableStateOf("") }
  var ytdlpInstallError by remember { mutableStateOf<String?>(null) }
  var ytdlpInstallJob by remember { mutableStateOf<Job?>(null) }
  val clipboardChecked = remember { mutableStateOf(false) }

  LaunchedEffect(suggestClipboardLinks) {
    if (!suggestClipboardLinks) return@LaunchedEffect
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      if (clipboardChecked.value) return@repeatOnLifecycle
      clipboardChecked.value = true
      val candidate =
        ClipboardLinkDetector.detect(
          rawText = readPrimaryClipText(context),
          lastOfferedUrl = lastOfferedClipboardLink,
        )
      if (candidate != null) {
        offeredUrl = candidate
        browserPreferences.lastOfferedClipboardLink.set(candidate)
      }
    }
  }

  fun proceedToPlay(url: String) {
    coroutineScope.launch {
      val extractedPlaylist =
        if (YtdlpManager.isPotentialPlaylistUrl(url)) {
          YtdlpManager.extractPlaylist(context, url, ytdlPreferences).getOrNull()
        } else {
          null
        }
      runCatching {
        streamEntryRepository.saveNormalEntry(
          canonicalSourceUri = url,
          fileName = MediaInfoParser.parseStreamTitle(url),
        )
      }
      if (extractedPlaylist != null) {
        YtdlpManager.playPlaylist(context, extractedPlaylist, "network_stream")
      } else {
        MediaUtils.playFile(url, context, "network_stream")
      }
    }
  }

  fun playLinkGatingYtdlp(url: String) {
    if (YtdlpManager.requiresYtdlp(url) && !YtdlpManager.isInstalled(context)) {
      pendingYtdlpUrl = url
      showYtdlpInstallPrompt = true
    } else {
      proceedToPlay(url)
    }
  }

  offeredUrl?.let { url ->
    AppAlertDialog(
      modifier = modifier,
      onDismissRequest = { offeredUrl = null },
      title = { Text(stringResource(R.string.clipboard_link_prompt_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = url,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      confirmButton = {
        AppDialogTextButton(
          onClick = {
            offeredUrl = null
            playLinkGatingYtdlp(url)
          },
        ) {
          Text(stringResource(R.string.ui_play_now))
        }
      },
      dismissButton = {
        AppDialogTextButton(onClick = { offeredUrl = null }) {
          Text(stringResource(R.string.generic_cancel))
        }
      },
    )
  }

  YtdlpInstallPromptDialog(
    isOpen = showYtdlpInstallPrompt,
    onInstall = {
      showYtdlpInstallPrompt = false
      ytdlpInstallError = null
      ytdlpInstallLastLog = ""
      showYtdlpInstallProgress = true
      ytdlpInstallJob =
        coroutineScope.launch {
          val success =
            YtdlpManager.runInstall(context) { log ->
              coroutineScope.launch(Dispatchers.Main) {
                ytdlpInstallLastLog = log
              }
            }
          if (success) {
            showYtdlpInstallProgress = false
            pendingYtdlpUrl?.let { proceedToPlay(it) }
            pendingYtdlpUrl = null
          } else {
            ytdlpInstallError = context.getString(R.string.ytdlp_install_failed)
          }
        }
    },
    onConfigure = {
      showYtdlpInstallPrompt = false
      pendingYtdlpUrl = null
      onOpenNetworkSettings()
    },
    onDismiss = {
      showYtdlpInstallPrompt = false
      pendingYtdlpUrl = null
    },
  )

  YtdlpInstallProgressDialog(
    isOpen = showYtdlpInstallProgress,
    lastLogLine = ytdlpInstallLastLog,
    error = ytdlpInstallError,
    onCancel = {
      ytdlpInstallJob?.cancel()
      ytdlpInstallJob = null
      showYtdlpInstallProgress = false
      pendingYtdlpUrl = null
    },
  )
}

/** Reads the clipboard's first item as text, skipping clips the system flagged as sensitive. */
private fun readPrimaryClipText(context: Context): String? =
  runCatching {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
    if (!clipboard.hasPrimaryClip()) return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true) {
      return null
    }
    clip.getItemAt(0)?.coerceToText(context)?.toString()
  }.getOrNull()
