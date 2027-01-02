// SPDX-License-Identifier: AGPL-3.0-or-later
package app.gyrolet.mpvrx.benchmark

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Matched synthetic workload for the standalone Blood Vulkan lab, not the player UI. */
class ComposeWaveformActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContent {
      val accent = Color(0xFFB9A5F5)
      MaterialTheme(colorScheme = darkColorScheme(primary = accent)) {
        var active by rememberSaveable { mutableStateOf(false) }
        Column(
          modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
          verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
          Text("mpvRx Graphics Lab", fontSize = 26.sp, color = MaterialTheme.colorScheme.onBackground)
          Text("Compose / HWUI · synthetic waveform", color = MaterialTheme.colorScheme.onSurfaceVariant)
          Column(
            modifier = Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().height(156.dp),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              repeat(14) { index ->
                val sample = ((index * 13 + 9) % 17) / 16f
                val height by animateDpAsState(
                  targetValue = (if (active) 12f + sample * 132f else 12f).dp,
                  animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                  label = "waveformBar",
                )
                Box(Modifier.weight(1f).height(height).background(accent, RoundedCornerShape(8.dp)))
              }
            }
            Button(
              onClick = { active = !active },
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(24.dp),
            ) {
              Text(if (active) "Reset waveform" else "Animate waveform")
            }
          }
          Text("No media decoding or playback surface is used.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}
