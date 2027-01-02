// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.preferences

import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R

internal enum class JellyfinHomeRow(
  @StringRes val titleRes: Int,
) {
  LIBRARIES(R.string.jellyfin_libraries),
  CONTINUE_WATCHING(R.string.jellyfin_continue_watching),
  NEXT_UP(R.string.jellyfin_next_up),
  RECENTLY_WATCHED(R.string.jellyfin_recently_watched),
  FAVORITES(R.string.jellyfin_favorites),
  LIBRARY_SECTIONS(R.string.jellyfin_home_row_library_sections),
  CRITICS_CHOICE(R.string.home_critics_choice),
  POPULAR_STUDIOS(R.string.jellyfin_home_row_popular_studios),
  DYNAMIC_SECTIONS(R.string.jellyfin_home_row_discovery),
  RECOMMENDATIONS(R.string.jellyfin_top_picks),
  MUSIC(R.string.ui_music),
}
