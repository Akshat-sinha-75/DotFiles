package com.akshat.dotfiles

import android.content.ClipData
import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

fun shareIntent(files: List<Choice>): Intent {
    require(files.isNotEmpty() && files.none { it.doc.directory })
    if (files.size == 1) return documentIntent(files.first().item.uri, files.first().doc.type, true)
    val types = files.map { it.doc.type.takeIf { t -> '/' in t } ?: "*/*" }.distinct()
    val families = types.map { it.substringBefore('/') }.distinct()
    val streams = files.mapTo(arrayListOf()) { it.item.uri }
    return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = types.singleOrNull() ?: families.singleOrNull()?.let { "$it/*" } ?: "*/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, streams)
        clipData = ClipData.newRawUri("Files", streams.first()).apply {
            streams.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

@Composable
fun PulseDot() {
    val loop = rememberInfiniteTransition(label = "Activity")
    val pulse by loop.animateFloat(.55f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "Dot")
    Box(Modifier.size(9.dp).graphicsLayer { alpha = pulse }.background(LocalHighlight.current, CircleShape))
}

@Composable
fun LayoutButton(lib: Library, model: BrowserModel) {
    val label = if (lib.grid) "List view" else "Grid view"
    IconButton({ model.update { it.copy(grid = !it.grid) } }, Modifier.semantics { contentDescription = label }) {
        val ink = LocalHighlight.current
        Canvas(Modifier.size(19.dp)) {
            val s = size.width / 5
            repeat(3) { row ->
                repeat(if (lib.grid) 1 else 3) { col ->
                    drawRoundRect(ink, Offset(col*2*s,row*2*s), androidx.compose.ui.geometry.Size(if (lib.grid) size.width else s,s),
                        androidx.compose.ui.geometry.CornerRadius(s/4))
                }
            }
        }
    }
}

@Composable
fun FileCollection(files: List<Choice>, lib: Library, model: BrowserModel, scroll: LazyGridState,
                   header: String?, open: (Choice) -> Unit, info: ((Document) -> Unit)? = null,
                   folder: ((Place) -> Unit)? = null) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val editable by model.editable.collectAsState()
    val ops = model.operations
    val totals by model.folderSizes.collectAsState()
    val indexing = model.scan.collectAsState().value == null
    val selected = remember { mutableStateMapOf<String, Choice>() }
    fun id(f: Choice) = f.item.uri.toString()
    fun toggle(f: Choice) {
        if (selected.remove(id(f)) == null) selected[id(f)] = f
    }
    LaunchedEffect(files) {
        if (selected.isNotEmpty()) {
            val keep = files.filter { id(it) in selected }
            selected.clear()
            keep.forEach { selected[id(it)] = it }
        }
    }
    BackHandler(selected.isNotEmpty()) { selected.clear() }
    var rename by remember { mutableStateOf<Choice?>(null) }
    rename?.let { item ->
        NameDialog("Rename", item.doc.name, { rename = null }) { name ->
            selected.clear()
            model.rename(item, name)
        }
    }
    var trash by remember { mutableStateOf<List<Choice>?>(null) }
    var zip by remember { mutableStateOf<List<Choice>?>(null) }
    trash?.let { targets ->
        Confirm("Move to Trash?", "Store ${targets.size} item(s) privately, including all nested and hidden files. Clearing app data or uninstalling removes them permanently.",
            "Move to Trash", { trash = null }) { selected.clear(); ops.trash(targets) }
    }
    zip?.let { targets ->
        NameDialog("Create ZIP", "", { zip = null }) { name -> selected.clear(); ops.compress(targets, name) }
    }
    val active = selected.isNotEmpty()
    Box(Modifier.fillMaxSize()) {
        val drag = Modifier.pointerInput(files, lib.grid, header != null) {
            coroutineScope {
                var anchor = -1
                var pointer = Offset.Zero
                var moved = false
                var previous = -1
                var initial = emptyMap<String, Choice>()
                var job: Job? = null
                fun index(): Int {
                    val hit = scroll.layoutInfo.visibleItemsInfo.firstOrNull {
                        pointer.x >= it.offset.x && pointer.x < it.offset.x + it.size.width &&
                            pointer.y >= it.offset.y && pointer.y < it.offset.y + it.size.height
                    } ?: return -1
                    return hit.index - if (header == null) 0 else 1
                }
                fun update() {
                    val end = index()
                    if (anchor < 0 || end !in files.indices || end == previous) return
                    val add = id(files[anchor]) !in initial
                    for (i in minOf(previous, end)..maxOf(previous, end)) {
                        val f = files[i]
                        val key = id(f)
                        val inRange = i in minOf(anchor,end)..maxOf(anchor,end)
                        if (if (inRange) add else key in initial) selected[key] = f else selected.remove(key)
                    }
                    previous = end
                }
                fun stop() { job?.cancel(); anchor = -1 }
                awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                        val pos = press.position
                        pointer = pos
                        moved = false
                        val start = index()
                        if (start in files.indices) {
                            focus.clearFocus()
                            anchor = start
                            initial = selected.toMap()
                            previous = start
                            toggle(files[start])
                            job = launch {
                                while (isActive) {
                                    delay(32)
                                    if (!moved) continue
                                    val dy = when {
                                        pointer.y < 34.dp.toPx() -> -9.dp.toPx()
                                        pointer.y > size.height - 100.dp.toPx() -> 9.dp.toPx()
                                        else -> 0f
                                    }
                                    if (dy != 0f && scroll.scrollBy(dy) != 0f) update()
                                }
                            }
                        }
                        try {
                            while (anchor >= 0) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == press.id } ?: break
                                change.consume()
                                if ((change.position - pos).getDistance() > viewConfiguration.touchSlop) moved = true
                                pointer = change.position
                                update()
                                if (!change.pressed) break
                            }
                        } finally { stop() }
                }
            }
        }
        LazyVerticalGrid(if (lib.grid) GridCells.Adaptive(146.dp) else GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize().then(drag), state = scroll,
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = if (active) 144.dp else 16.dp)) {
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(header, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            }
            items(files, key = { id(it) }) { f ->
                val doc = f.doc
                val checked = id(f) in selected
                val detail = if (doc.directory) totals[f.item]?.label(context)
                    ?: if (indexing) "Calculating..." else "Size unavailable"
                else listOfNotNull(doc.size?.let { Formatter.formatFileSize(context, it) } ?: "Size unknown",
                    if (info == null) f.parent.name else null).joinToString("  /  ")
                val click: () -> Unit = { if (active) toggle(f) else open(f) }
                val actions: @Composable () -> Unit = {
                    if (active) Checkbox(checked, { toggle(f) }, colors = CheckboxDefaults.colors(checkedColor = LocalHighlight.current, checkmarkColor = MaterialTheme.colorScheme.background))
                    else if (info != null) IconButton({ info(doc) }) { Icon(Icons.Default.Info, "Info for ${doc.name}", tint = Muted) }
                    else if (!doc.directory) TextButton({ folder?.invoke(f.parent) }) { Text("Folder") }
                }
                Box(Modifier.animateItem().semantics {
                    onLongClick("Select") { toggle(f); true }
                }) {
                    if (lib.grid) {
                        Surface(shape = RoundedCornerShape(20.dp), color = if (checked) SelectionPanel else Panel,
                            border = if (checked) BorderStroke(1.dp, LocalHighlight.current) else null) {
                            Column(Modifier.fillMaxWidth().clickable(onClick = click).padding(10.dp)) {
                                if (!doc.directory) Thumbnail(f, Modifier.fillMaxWidth().height(120.dp))
                                else Box(Modifier.fillMaxWidth().height(120.dp).background(LocalHighlight.current.copy(alpha = .08f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(56.dp), tint = LocalHighlight.current)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(doc.name, Modifier.weight(1f), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                                    actions()
                                }
                                Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                            }
                        }
                    } else FileRow(doc.name, detail, doc.directory, click, file = f, checked = checked, action = actions)
                }
            }
        }
        AnimatedVisibility(active, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val targets = selected.values.toList()
            val writable = targets.all { it.parent.tree in editable }
            fun transfer(move: Boolean) {
                ops.select(targets, move)
                selected.clear()
                if (info == null) folder?.invoke(targets.first().parent)
            }
            val ink = MaterialTheme.colorScheme.onSurface
            val shareable = targets.isNotEmpty() && targets.none { it.doc.directory }
            var more by remember { mutableStateOf(false) }
            Surface(shape = RoundedCornerShape(32.dp), shadowElevation = 9.dp,
                color = Panel, contentColor = ink, border = BorderStroke(1.dp, Outline),
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ selected.clear() }) { Icon(Icons.Default.Close, "Clear selection", Modifier.size(20.dp)) }
                        Text("${selected.size} selected", Modifier.weight(1f), maxLines = 1)
                        TextButton(onClick = { files.forEach { selected[id(it)] = it } }) { Text("All shown") }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Outline)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val compact = maxWidth < 288.dp
                        val narrow = maxWidth < 240.dp
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            if (shareable) IslandAction(R.drawable.action_share, "Share") {
                                try { context.startActivity(Intent.createChooser(shareIntent(targets), "Share files")) }
                                catch (_: Exception) { Toast.makeText(context, "Could not share. Try fewer files.", Toast.LENGTH_LONG).show() }
                            }
                            IslandAction(R.drawable.action_copy, "Copy") { transfer(false) }
                            if (writable) {
                                IslandAction(R.drawable.action_move, "Move") { transfer(true) }
                                if (!compact || !shareable) IslandAction(R.drawable.action_zip, "ZIP") { zip = targets }
                                if (!narrow) IslandAction(R.drawable.action_trash, "Trash") { trash = targets }
                            }
                            Box {
                                IconButton({ more = true }) { Icon(Icons.Default.MoreVert, "More actions") }
                                DropdownMenu(more, { more = false }, shape = RoundedCornerShape(20.dp), containerColor = Panel) {
                                    val single = targets.singleOrNull()
                                    if (writable && single != null && single.doc.supports(android.provider.DocumentsContract.Document.FLAG_SUPPORTS_RENAME)) {
                                        DropdownMenuItem(text = { Text("Rename") }, onClick = {
                                            more = false
                                            rename = single
                                        })
                                    }
                                    DropdownMenuItem(text = { Text("Invert selection") }, onClick = {
                                        more = false
                                        files.forEach { toggle(it) }
                                    })
                                    if (writable && compact && shareable) DropdownMenuItem(text = { Text("ZIP") },
                                        onClick = { more = false; zip = targets })
                                    if (writable && narrow) DropdownMenuItem(text = { Text("Trash") },
                                        onClick = { more = false; trash = targets })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IslandAction(drawable: Int, label: String, action: () -> Unit) {
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState()) {
        IconButton(action) { Icon(painterResource(drawable), label, Modifier.size(22.dp)) }
    }
}
