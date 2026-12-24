package com.mprx.rs

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.mprx.rs.bridge.NativeBridge
import com.mprx.rs.ui.theme.MprxTheme
import com.mprx.rs.ui.MprxApp

/**
 * Single-activity host (PLAN.md §4 app layout). All screens and the player
 * are Compose content; the activity itself only handles system concerns:
 * permission flow, core init, orientation requests.
 */
class MainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private var permissionCallback: ((Boolean) -> Unit)? = null

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionCallback?.invoke(granted)
        }

    fun requestVideoPermission(onResult: (Boolean) -> Unit) {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
        } else {
            permissionCallback = onResult
            requestPermission.launch(permission)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Core init (P0-02): state DB + event dispatch + logcat sink.
        val initialized = runCatching {
            NativeBridge.init(filesDir.absolutePath)
        }.getOrElse { false }
        if (initialized) {
            android.util.Log.d("mprx_ui", "bridge: ${NativeBridge.nativePing()}")
        } else {
            android.util.Log.e("mprx_ui", "core init failed")
        }

        // Notification permission for the media notification (FR-PL-18).
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        com.mprx.rs.ui.UiState.loadFromCore()

        setContent {
            MprxTheme(theme = com.mprx.rs.ui.UiState.theme) {
                MprxApp(this)
            }
        }
    }

    override fun onDestroy() {
        // Process death: leave the core alone — the player survives for
        // background audio (FR-PL-17). Explicit close is handled by the UI.
        super.onDestroy()
    }
}
