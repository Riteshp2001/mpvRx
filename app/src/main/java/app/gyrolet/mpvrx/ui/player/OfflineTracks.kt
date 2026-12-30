package app.gyrolet.mpvrx.ui.player

internal fun List<TrackNode>.offlineGroup(selected: TrackNode): List<TrackNode> {
  val group = filter {
    if (selected.external == true) {
      it.external == true && it.externalFilename == selected.externalFilename
    } else {
      it.external != true
    }
  }
  return if (group.all { it.ffIndex != null }) group.sortedBy { it.ffIndex } else group
}
