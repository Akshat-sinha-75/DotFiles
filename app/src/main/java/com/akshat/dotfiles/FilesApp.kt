package com.akshat.dotfiles

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*

@Composable
fun FilesApp(model: BrowserModel = viewModel()) {
    val settings by model.library.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalHighlight provides if (LocalLight.current) listOf(Accent, Color.Black, Color(0xFF965B00), Color(0xFF007942))
            .getOrElse(settings.accent) { Accent } else accentChoices.getOrElse(settings.accent) { accentChoices.first() }.second.let { if (it == Accent) Color(0xFFFF565D) else it },
        LocalCompactRows provides settings.compact,
    ) { Workspace(model, settings) }
}

@Composable
private fun Workspace(model: BrowserModel, library: Library) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val compact = LocalConfiguration.current.fontScale >= 1.8f || LocalConfiguration.current.screenHeightDp < 480
    val typing = compact && WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val encoded by model.path.collectAsStateWithLifecycle()
    val path = remember(encoded) { places(encoded) }
    val grants by model.grants.collectAsStateWithLifecycle()
    val connecting by model.connecting.collectAsStateWithLifecycle()
    val revision by model.revision.collectAsStateWithLifecycle()
    var analysis by rememberSaveable { mutableStateOf(false) }
    var trash by rememberSaveable { mutableStateOf(false) }
    var explore by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf(Category.ALL) }
    val volumes by model.volumes.collectAsStateWithLifecycle()
    val sources = volumes.ifEmpty { library.roots }
    val changes by model.changes.collectAsStateWithLifecycle()
    LaunchedEffect(sources, library.hidden, if (volumes.isEmpty()) revision else 0) {
        model.rescan(sources, library.hidden)
    }
    val screens = rememberSaveableStateHolder()
    val notices = remember { SnackbarHostState() }
    LaunchedEffect(model) { for (message in model.messages) notices.showSnackbar(message) }
    LifecycleResumeEffect(Unit) {
        model.refresh()
        onPauseOrDispose { }
    }
    var requestEdit by rememberSaveable { mutableStateOf(false) }
    val editable by model.editable.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        if (it != null) model.connect(it, requestEdit)
    }
    val choose: (Boolean) -> Unit = { edit ->
        requestEdit = edit
        try { picker.launch(null) }
        catch (_: ActivityNotFoundException) { model.messages.trySend("No system folder picker available") }
    }
    val pick = { choose(false) }
    val addEditable = { choose(true) }
    var opening by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(encoded) { onDispose { opening?.cancel() } }
    val send: (Place, Boolean) -> Unit = { item, share ->
        if (opening?.isActive != true) opening = scope.launch {
            model.send(item, share) { intent ->
                if (intent.resolveActivity(context.packageManager) == null) throw ActivityNotFoundException()
                context.startActivity(if (share) Intent.createChooser(intent, "Share file") else intent)
            }
        }
    }
    val navigate: (List<Place>) -> Unit = { next ->
        for (index in next.size + 1..path.size) screens.removeState("folder$index")
        model.navigate(next)
    }
    // Keep each ancestor's grid alive while its child reads and sorts on IO.
    val grids = List(path.size) { depth ->
        key(depth, path[depth].uri) { androidx.compose.foundation.lazy.grid.rememberLazyGridState() }
    }
    fun closeExplore() { screens.removeState("explore"); explore = false }
    fun closeAnalysis() { screens.removeState("analysis"); analysis = false }
    fun home() {
        trash = false
        closeExplore()
        closeAnalysis()
        navigate(emptyList())
    }
    if (trash) {
        Page(true) { TrashScreen(model, ::home) { trash = false } }
        TransferUi(model, null, { trash = false; navigate(it) }, addEditable, showPending = false)
        return
    }
    if (explore && path.isEmpty()) {
        screens.SaveableStateProvider("explore") {
            Page(true) { Explore(model, category, ::closeExplore, { navigate(listOf(it)) }, send, ::home) }
        }
        TransferUi(model, null, navigate, addEditable)
        return
    }
    if (analysis && path.isEmpty()) {
        screens.SaveableStateProvider("analysis") {
            Page(true) { Analysis(model, ::closeAnalysis, { trash = true }, {
                navigate(listOf(it))
            }) { category = it; explore = true } }
        }
        return
    }
    BackHandler(path.isNotEmpty()) { navigate(path.dropLast(1)) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            MotionField(path.isEmpty())
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 18.dp)) {
                if (!typing || path.isEmpty()) Row(Modifier.heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (path.isNotEmpty()) IconButton({ navigate(path.dropLast(1)) }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back")
                    }
                    if (path.isNotEmpty()) HomeButton(::home)
                    if (path.isEmpty()) Options(library, model, null, false, addEditable, pick) { analysis = true }
                    PulseDot()
                    Spacer(Modifier.width(10.dp))
                    val current = path.lastOrNull()
                    Text(if (compact && current != null) current.name else "DOT FILES", Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    if (compact && current != null && (!current.local || !current.root)) PinButton(current, library, model)
                    if (path.isNotEmpty() || sources.isNotEmpty()) IconButton(model::refresh) { Icon(Icons.Default.Refresh, "Refresh") }
                    if (current != null && !compact) LayoutButton(library, model)
                    if (current != null) Options(library, model, current, current.tree in editable, addEditable, pick) {}
                }
                if (!typing) DotDivider()
                if (connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
                TransferUi(model, path.lastOrNull(), navigate, addEditable)
                screens.SaveableStateProvider("folder${path.size}") {
                    Page(path) {
                    if (path.isEmpty()) Home(library, grants, model, pick, navigate, send, volumes, { analysis = true }, { trash = true }) { category = it; explore = true }
                    else key(path.last().uri.toString()) {
                        RealFolder(path, library, model, revision + changes, navigate, pick, send, scroll = grids.last())
                    }
                    }
                }
            }
            SnackbarHost(notices, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Options(lib: Library, model: BrowserModel, folder: Place?, editable: Boolean, add: () -> Unit, pick: () -> Unit, analyze: () -> Unit) {
    var create by remember { mutableStateOf(false) }
    if (create && folder != null) NameDialog("New folder", "", { create = false }) {
        model.operations.newFolder(folder, it)
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton({ expanded = true }) { Icon(if (folder == null) Icons.Default.Menu else Icons.Default.MoreVert, "Options") }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.widthIn(min = 240.dp), shape = RoundedCornerShape(22.dp), containerColor = Panel) {
            if (folder == null) {
                Text("DOT FILES", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                val toggle = LocalToggle.current
                DropdownMenuItem(text = { Text("Light mode") }, trailingIcon = { Switch(LocalLight.current, null) },
                    onClick = { toggle(); expanded = false })
                if (model.volumes.collectAsState().value.isNotEmpty() || lib.roots.isNotEmpty())
                    DropdownMenuItem(text = { Text("Analyze storage") }, onClick = { expanded = false; analyze() })
                HorizontalDivider()
            }
            if (folder == null && model.volumes.collectAsState().value.isNotEmpty()) {
                val scan by model.scan.collectAsState()
                DropdownMenuItem(text = { Text("Sync Gallery") }, enabled = scan != null, onClick = {
                    expanded = false
                    scan?.let { model.operations.syncGallery(it) }
                })
            }
            if (folder == null) DropdownMenuItem(text = { Text("Connect a folder") }, onClick = { expanded = false; pick() })
            if (folder == null || !editable) {
                DropdownMenuItem(text = { Text("Add editable folder") }, onClick = { expanded = false; add() })
            } else {
                DropdownMenuItem(text = { Text("New folder") }, onClick = { expanded = false; create = true })
            }
            if (folder != null) {
                DropdownMenuItem(text = { Text(if (lib.grid) "List view" else "Grid view") },
                    onClick = { model.update { it.copy(grid = !it.grid) }; expanded = false })
                Order.entries.forEach { order ->
                    DropdownMenuItem(text = { Text("Sort by " + order.label.lowercase()) },
                        trailingIcon = { if (lib.order == order) Icon(Icons.Default.Check, "Selected") },
                        onClick = {
                            model.update { it.copy(order = order) }
                            expanded = false
                        })
                }
                DropdownMenuItem(text = { Text("Descending") },
                    trailingIcon = { Checkbox(lib.descending, null) },
                    onClick = { model.update { it.copy(descending = !it.descending) } })
                HorizontalDivider()
            }
            if (folder == null) {
                DropdownMenuItem(text = { Text(if (lib.grid) "List view" else "Grid view") },
                    onClick = { model.update { it.copy(grid = !it.grid) }; expanded = false })
                DropdownMenuItem(text = { Text("Compact rows") }, trailingIcon = { Checkbox(lib.compact, null) },
                    onClick = { model.update { it.copy(compact = !it.compact) } })
                DropdownMenuItem(text = { Text("Accent · " + (if (LocalLight.current && lib.accent == 1) "Black" else accentChoices.getOrElse(lib.accent) { accentChoices.first() }.first)) },
                    trailingIcon = { Box(Modifier.size(16.dp).background(LocalHighlight.current, CircleShape)) },
                    onClick = { model.update { it.copy(accent = (it.accent + 1) % accentChoices.size) } })
            }
            DropdownMenuItem(text = { Text("Show hidden files") },
                trailingIcon = { Checkbox(lib.hidden, null) },
                onClick = { model.update { it.copy(hidden = !it.hidden) } })
            DropdownMenuItem(text = { Text("Remember opened files") },
                trailingIcon = { Checkbox(lib.history, null) },
                onClick = { model.update { it.copy(history = !it.history) } })
            DropdownMenuItem(text = { Text("Clear history") }, enabled = lib.recent.isNotEmpty(),
                onClick = {
                    model.update { it.copy(recent = emptyList()) }
                    expanded = false
                })
        }
    }
}

@Composable
private fun Home(lib: Library, grants: Set<String>?, model: BrowserModel, pick: () -> Unit,
                 navigate: (List<Place>) -> Unit, send: (Place, Boolean) -> Unit, volumes: List<Place>, analyze: () -> Unit, trash: () -> Unit, explore: (Category) -> Unit) {
    val editable by model.editable.collectAsStateWithLifecycle()
    var remove by remember { mutableStateOf<Place?>(null) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 18.dp)) {
        item {
            Text("FILES", Modifier.semantics { heading() }, style = MaterialTheme.typography.displayLarge)
        }
        if (grants == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        else if (volumes.isEmpty()) item { AccessCard(model) }
        if (volumes.isNotEmpty() || lib.roots.isNotEmpty()) {
            item { Capacity({ explore(Category.ALL) }, analyze, model.changes.collectAsState().value) }
            items(volumes, key = { it.tree }) { root ->
                FileRow(root.name, if (root.tree in editable) "Browse files" else "Read only", true,
                    { navigate(listOf(root)) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(end = 14.dp)) }
            }
        }
        item { TrashIsland(model.operations, trash) }
        if (volumes.isNotEmpty() || lib.roots.isNotEmpty()) item { CategoryPanel(model, explore) }
        val locations = (lib.pins + lib.roots).distinctBy { it.uri }.filterNot { it.local && (it.root || it.tree !in grants.orEmpty()) }
        if (locations.isNotEmpty()) item { Section("LOCATIONS") }
        items(locations, key = { it.uri.toString() }) { place ->
            val missing = grants != null && place.tree !in grants
            val pinned = lib.pins.any { it.uri == place.uri }
            FileRow(place.name, when {
                missing -> "Access lost · Reconnect"
                pinned -> "Pinned folder"
                place.tree in editable -> "Editable"
                else -> "Read only"
            }, true, { if (missing) pick() else navigate(listOf(place)) }) {
                if (place.root) IconButton({ remove = place }) {
                    Icon(Icons.Default.Close, "Remove shortcut for ${place.name}")
                } else IconButton({ model.pin(place) }) { Icon(Icons.Default.Star, "Unpin ${place.name}") }
            }
        }
        val recent = lib.recent.filter { (!it.local || it.tree in grants.orEmpty()) && (lib.hidden || !it.name.startsWith('.')) }
        if (recent.isNotEmpty()) item { Section("RECENTLY OPENED") }
        items(recent, key = { "recent" + it.uri }) { file ->
            val missing = grants != null && file.tree !in grants
            FileRow(file.name, if (missing) "Access lost · Reconnect"
                else (volumes + lib.roots).find { it.tree == file.tree }?.name.orEmpty(),
                false, { if (missing) pick() else send(file, false) }, file = Choice(file, Document(file.id, file.name, ""))) {
                IconButton({ model.update { it.copy(recent = it.recent - file) } }) {
                    Icon(Icons.Default.Close, "Forget ${file.name}")
                }
            }
        }
    }
    remove?.let { location ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remove shortcut?") },
            text = { Text("Dot Files will forget ${location.name}, its pins and its history. Your files stay where they are.") },
            confirmButton = { TextButton({ model.remove(location); remove = null }) { Text("Remove") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } })
    }
}

fun BrowserModel.pin(place: Place) = update { lib ->
    val remaining = lib.pins.filterNot { it.uri == place.uri }
    lib.copy(pins = if (remaining.size == lib.pins.size) listOf(place) + remaining else remaining)
}

@Composable
fun Section(label: String) {
    Text(label, Modifier.padding(top = 16.dp, bottom = 8.dp).semantics { heading() },
        color = LocalHighlight.current, style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(name: String, detail: String, folder: Boolean, open: () -> Unit, longPress: (() -> Unit)? = null, file: Choice? = null, checked: Boolean = false, action: @Composable () -> Unit) {
    val compact = LocalCompactRows.current
    val height = if (compact) 52.dp else 68.dp
    Surface(color = when {
        checked -> SelectionPanel
        folder -> Panel
        else -> Color.Transparent
    }, shape = RoundedCornerShape(20.dp),
        border = if (folder) BorderStroke(1.dp, if (checked) LocalHighlight.current else Outline) else null) {
        Row(Modifier.fillMaxWidth().heightIn(min = height), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).combinedClickable(role = Role.Button, onClick = open, onLongClick = longPress)
                .heightIn(min = height).padding(horizontal = 14.dp, vertical = if (compact) 4.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (file != null && !folder) Thumbnail(file, Modifier.size(if (compact) 38.dp else 52.dp))
                else Icon(painterResource(if (folder) R.drawable.ic_folder else R.drawable.ic_file), null, tint = LocalHighlight.current)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            action()
        }
    }
}
