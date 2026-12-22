package io.github.dertechnikerhd.colorsourceremote

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: RemoteViewModel by viewModels()
    private val askForNotification = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)   // liegt während der Show offen
        ConnectionService.onEnd = { model.stop(); finishAndRemoveTask() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.map { it.connected && !it.demo }.distinctUntilChanged().collect { if (it) holdConnection() }
            }
        }
        setContent {
            val state by model.state.collectAsState()
            RemoteTheme { RemoteApp(state, model) }
        }
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) ConnectionService.onEnd = null
        super.onDestroy()
    }

    /** Startet den Dienst, solange die App noch sichtbar ist: Aus dem Hintergrund erlaubt Android das nicht. */
    private fun holdConnection() {
        // Ohne Erlaubnis läuft der Dienst trotzdem, nur der Hinweis mit "Trennen" fehlt
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            askForNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
        ConnectionService.start(this)
    }

    override fun onStart() { super.onStart(); model.start() }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.hide()
    }
}
