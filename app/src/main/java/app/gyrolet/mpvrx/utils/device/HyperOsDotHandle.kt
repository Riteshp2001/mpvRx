/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.device

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.gyrolet.mpvrx.ui.player.NoDotPlayerActivity
import app.gyrolet.mpvrx.utils.logging.Log

object HyperOsDotHandle {
  private const val TAG = "HyperOsDotHandle"

  fun shouldHideDots(context: Context): Boolean = DeviceFormFactor.isMiuiOrHyperOsTablet(context)

  fun syncComponentState(
    context: Context,
    hideDots: Boolean = shouldHideDots(context),
  ) {
    val packageManager = context.packageManager
    val desiredState =
      if (hideDots) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
      } else {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
      }
    val componentName = ComponentName(context, NoDotPlayerActivity::class.java)
    runCatching {
      if (packageManager.getComponentEnabledSetting(componentName) != desiredState) {
        packageManager.setComponentEnabledSetting(
          componentName,
          desiredState,
          PackageManager.DONT_KILL_APP,
        )
      }
    }.onFailure { error ->
      Log.w(TAG, "Failed to update ${componentName.className}", error)
    }
  }

  fun redirectIfNeeded(activity: Activity): Boolean {
    if (activity.javaClass == NoDotPlayerActivity::class.java) return false
    if (!shouldHideDots(activity)) return false

    syncComponentState(activity, hideDots = true)
    val redirectIntent =
      Intent(activity.intent).apply {
        setClass(activity, NoDotPlayerActivity::class.java)
        if (activity.callingActivity != null) {
          addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)
        }
      }
    return runCatching {
      activity.startActivity(redirectIntent)
      disableActivityTransition(activity)
      activity.finish()
      true
    }.getOrElse { error ->
      Log.w(TAG, "Failed to redirect to ${NoDotPlayerActivity::class.java.name}", error)
      false
    }
  }

  @Suppress("DEPRECATION")
  private fun disableActivityTransition(activity: Activity) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
      activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
    } else {
      activity.overridePendingTransition(0, 0)
    }
  }
}
