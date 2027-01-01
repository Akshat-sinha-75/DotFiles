package com.akshat.dotfiles

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.*
import androidx.compose.runtime.*
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.IO) {
                    runCatching { Meter.schedule(applicationContext) }
                    while (isActive) {
                        Meter.refresh(applicationContext)
                        delay(60_000)
                    }
                }
            }
        }
        val prefs = getSharedPreferences("appearance", MODE_PRIVATE)
        setContent {
            var light by remember { mutableStateOf(prefs.getBoolean("light", false)) }
            LaunchedEffect(light) {
                val bars = if (light) SystemBarStyle.light(0, android.graphics.Color.BLACK)
                    else SystemBarStyle.dark(0)
                enableEdgeToEdge(bars, bars)
            }
            val toggle: () -> Unit = {
                light = !light
                prefs.edit().putBoolean("light", light).apply()
            }
            CompositionLocalProvider(LocalLight provides light, LocalToggle provides toggle) {
                DotFilesTheme { FilesApp() }
            }
        }
    }
}
