package com.akshat.dotfiles

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.*
import java.io.File

fun Usage.label(context: Context): String {
    if (unknown > 0 && bytes == 0L) return "Size unknown"
    return (if (unknown > 0) "At least " else "") + Formatter.formatFileSize(context, bytes)
}

data class InstalledApp(val id: String, val name: String, val usage: Usage)

@Suppress("DEPRECATION")
fun installedApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(launcher, 0).map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }.map { app ->
            val sizes = (listOf(app.sourceDir) + app.splitSourceDirs.orEmpty()).distinct().map {
                runCatching { File(it).length() }.getOrDefault(0L)
            }
            InstalledApp(app.packageName, runCatching { app.loadLabel(pm).toString() }.getOrDefault(app.packageName),
                Usage(1, sizes.sum(), if (sizes.any { it <= 0 }) 1 else 0))
        }.sortedByDescending { it.usage.bytes }
}

@Composable
fun AppsList(model: BrowserModel, query: String) {
    val context = LocalContext.current
    val apps by model.apps.collectAsState()
    val matches = remember(apps, query) {
        apps.orEmpty().filter { it.name.contains(query.trim(), true) || it.id.contains(query.trim(), true) }
    }
    Text("Installed apps with launcher icons. Package sizes exclude data and cache. Tap an app for Android settings.",
        style = MaterialTheme.typography.bodySmall, color = Muted)
    if (apps == null) Text("App sizes unavailable")
    else if (matches.isEmpty()) Text("No matching apps")
    key(query) {
        LazyColumn {
            items(matches, key = { it.id }) { app ->
                var icon by remember(app) { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(app) {
                    icon = withContext(Dispatchers.IO) {
                        runCatching { context.packageManager.getApplicationIcon(app.id).toBitmap(96, 96) }.getOrNull()
                    }
                }
                Row(Modifier.fillMaxWidth().clickable {
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.id, null)))
                    } catch (_: Exception) {
                        Toast.makeText(context, "App info unavailable", Toast.LENGTH_SHORT).show()
                    }
                }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp)) { icon?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) } }
                    Text(app.name, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(app.usage.label(context), style = MaterialTheme.typography.bodySmall, color = LocalHighlight.current)
                }
            }
        }
    }
}
