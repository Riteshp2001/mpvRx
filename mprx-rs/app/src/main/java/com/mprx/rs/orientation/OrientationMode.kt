package com.mprx.rs.orientation

import android.app.Activity
import android.content.pm.ActivityInfo

/**
 * The 8 orientation modes (FR-OR-01). Persisted per-video by the core
 * (`orientation:<uri>` setting, FR-OR-02).
 */
enum class OrientationMode(val label: String) {
    FREE("Free"),
    VIDEO("Video"),
    PORTRAIT("Portrait"),
    REVERSE_PORTRAIT("Reverse Portrait"),
    SENSOR_PORTRAIT("Sensor Portrait"),
    LANDSCAPE("Landscape"),
    REVERSE_LANDSCAPE("Reverse Landscape"),
    SENSOR_LANDSCAPE("Sensor Landscape");

    fun apply(activity: Activity) {
        activity.requestedOrientation = when (this) {
            FREE -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            VIDEO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR // refined at video size (FR-OR-01)
            PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            SENSOR_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
            REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            SENSOR_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    companion object {
        fun fromName(name: String?): OrientationMode =
            entries.firstOrNull { it.name == name } ?: FREE
    }
}
