package com.example.gl

import android.opengl.GLSurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.MatchStateSnapshot

@Composable
fun TacticalGlView(
    snapshot: MatchStateSnapshot,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val renderer = remember { TacticalGlRenderer() }
    renderer.snapshot = snapshot

    val glView = remember {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(glView) {
        glView.onResume()
        onDispose {
            glView.onPause()
        }
    }

    AndroidView(
        factory = { glView },
        modifier = modifier,
        update = {
            renderer.snapshot = snapshot
        }
    )
}
