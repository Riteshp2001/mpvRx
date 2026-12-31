/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

/**
 * Activity subclass carrying `miui.window.DOT_ENABLED=false` so MIUI/HyperOS builds that honor
 * activity-level window properties automatically hide the three-dot handle during playback.
 */
class NoDotPlayerActivity : PlayerActivity()
