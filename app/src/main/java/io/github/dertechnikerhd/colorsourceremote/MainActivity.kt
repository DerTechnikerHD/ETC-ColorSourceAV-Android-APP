package io.github.dertechnikerhd.colorsourceremote

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {
    private val model: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)   // liegt während der Show offen
        setContent {
            val state by model.state.collectAsState()
            RemoteTheme { RemoteApp(state, model) }
        }
    }

    override fun onStart() { super.onStart(); model.start() }
    override fun onStop() { super.onStop(); model.stop() }
}
