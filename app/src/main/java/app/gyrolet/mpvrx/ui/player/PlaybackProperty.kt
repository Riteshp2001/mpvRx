// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.ui.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/** A native-backed property that remains safe to access before the libmpv core exists. */
class PlaybackProperty<T> internal constructor(
  internal val format: Int,
  private val reader: (String) -> T?,
  private val subscribe: (String, Int, () -> Unit) -> Unit,
) {
  private val states = ConcurrentHashMap<String, MutableStateFlow<T?>>()

  // One read-only view per property. Compose keys collection on the flow instance, so handing out a
  // new wrapper on every read restarted the collector each time the reading composable recomposed.
  private val views = ConcurrentHashMap<String, StateFlow<T?>>()

  operator fun get(property: String): StateFlow<T?> {
    views[property]?.let { return it }
    val candidate = MutableStateFlow<T?>(null)
    val existing = states.putIfAbsent(property, candidate)
    val state = existing ?: candidate
    if (existing == null) {
      subscribe(property, format) { state.value = reader(property) }
    }
    return views.getOrPut(property) { state.asStateFlow() }
  }

  internal fun emit(
    property: String,
    value: T?,
  ) {
    states[property]?.value = value
  }

  internal fun cachedValue(property: String): T? = states[property]?.value

  internal fun clearMatching(matches: (String) -> Boolean) {
    states.forEach { (property, state) -> if (matches(property)) state.value = null }
  }

  internal fun refreshMatching(
    matches: (String) -> Boolean,
    read: (String) -> T?,
  ) {
    states.forEach { (property, state) -> if (matches(property)) state.value = read(property) }
  }

  internal fun reobserve() {
    states.forEach { (property, state) ->
      subscribe(property, format) { state.value = reader(property) }
    }
  }
}

/** UI subscriptions must never wait for the worker that owns the native core. */
internal fun dispatchPropertyRegistration(
  onMain: Boolean,
  ownsNativeLock: Boolean,
  enqueue: (() -> Unit) -> Unit,
  register: () -> Unit,
) {
  if (onMain && !ownsNativeLock) enqueue(register) else register()
}
