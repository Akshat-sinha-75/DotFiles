package com.akshat.dotfiles

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun AccessCard(model: BrowserModel) {
    val context = LocalContext.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.refresh() }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.refresh() }
    val prefs = remember { context.getSharedPreferences("device_access", 0) }
    val modern = Build.VERSION.SDK_INT >= 30
    Surface(shape = RoundedCornerShape(20.dp), color = Panel, border = BorderStroke(1.dp, Outline)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("Scan this device", style = MaterialTheme.typography.headlineMedium)
            Text(if (modern) "Allow all files access in Android settings, then come back. Dot Files will scan shared storage automatically."
                else "Allow storage access to find files and folders on this device automatically.",
                Modifier.padding(vertical = 10.dp), color = Muted)
            Text("The index stays on this device. Private app data is excluded.", color = Muted,
                style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                val uri = Uri.parse("package:${context.packageName}")
                if (Build.VERSION.SDK_INT >= 30) {
                    try { settings.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, uri)) }
                    catch (_: android.content.ActivityNotFoundException) {
                        try { settings.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                        catch (_: android.content.ActivityNotFoundException) {
                            model.messages.trySend("Open Settings → Special app access → All files access → Dot Files")
                        }
                    }
                } else {
                    val activity = context as? android.app.Activity
                    if (prefs.getBoolean("asked", false) && activity != null &&
                        !activity.shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                        settings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
                    } else {
                        prefs.edit().putBoolean("asked", true).apply()
                        legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                    }
                }
            }, modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) { Text("Allow storage access") }
        }
    }
}

@Composable
fun CategoryPanel(model: BrowserModel, open: (Category) -> Unit) {
    val groups by model.categories.collectAsState()
    val apps by model.apps.collectAsState()
    val result by model.scan.collectAsState()
    val checked by model.scanCount.collectAsState()
    val scan = result
    if (scan == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Scanning · $checked items found", color = Muted, style = MaterialTheme.typography.bodySmall)
    } else {
        Text("${scan.entries.size} items" + if (scan.missed > 0) " · ${scan.missed} folders unavailable" else "",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        listOf(Category.DOWNLOADS, Category.IMAGE, Category.VIDEO, Category.AUDIO, Category.DOCUMENT, Category.APPS).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { category ->
                    Surface(onClick = { open(category) }, modifier = Modifier.weight(1f),
                        color = Panel, border = BorderStroke(1.dp, Outline), shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text(category.title, style = MaterialTheme.typography.titleMedium)
                            val count = if (category == Category.APPS) apps?.size else groups[category]?.count ?: 0
                            Text(count?.toString() ?: "Unavailable", style = MaterialTheme.typography.bodySmall, color = LocalHighlight.current)
                        }
                    }
                }
            }
        }
    }
}
