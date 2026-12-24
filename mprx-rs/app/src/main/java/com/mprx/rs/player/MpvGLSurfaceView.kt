package com.mprx.rs.player

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.SurfaceHolder
import com.mprx.rs.bridge.NativeBridge
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * GL surface that renders libmpv frames through the Rust core
 * (mpv render API, PLAN.md §5.1). RENDERMODE_WHEN_DIRTY: the core sends
 * `renderUpdate` events, each one triggers exactly one frame render.
 */
class MpvGLSurfaceView(context: Context) : GLSurfaceView(context) {

    private val surfaceSize = AtomicReference(Pair(0, 0))

    private val renderer = object : Renderer {
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // The mpv render context needs a current GL context for its
            // get_proc_address resolution — create it here (GL thread).
            runCatching { NativeBridge.nativeInitRender() }
                .onFailure { android.util.Log.e("mprx_ui", "init render: $it") }
        }

        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            surfaceSize.set(Pair(width, height))
            requestRender()
        }

        override fun onDrawFrame(gl: GL10?) {
            val (w, h) = surfaceSize.get()
            if (w > 0 && h > 0) {
                NativeBridge.nativeRender(w, h, 0, true)
            }
        }
    }

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Called from the event dispatcher thread on `renderUpdate` events. */
    fun onRenderUpdate() {
        requestRender()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // Stop GL work before the surface goes away; the core keeps the mpv
        // render context alive (audio continues in background, FR-PL-17).
        super.surfaceDestroyed(holder)
    }
}
