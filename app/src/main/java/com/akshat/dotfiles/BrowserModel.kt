package com.akshat.dotfiles

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.io.FileNotFoundException

sealed interface Contents {
    data object Loading : Contents
    data class Problem(val message: String, val denied: Boolean = false) : Contents
    data class Ready(val rows: List<Document>) : Contents
}

class BrowserModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val storage = TreeStorage(app)
    val operations = Operations(app, storage, viewModelScope, ::refresh)
    val editable = MutableStateFlow(emptySet<String>())
    private val store = LibraryStore(app)
    val messages = Channel<String>(Channel.BUFFERED)
    val library = store.data.map { it.library() }.flowOn(Dispatchers.IO)
        .catch { messages.send("Couldn’t read preferences") }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Library())
    val path = saved.getStateFlow("path", "[]")
    val grants = MutableStateFlow<Set<String>?>(null)
    val revision = MutableStateFlow(0)
    val connecting = MutableStateFlow(false)
    private var refreshing: Job? = null
    val volumes = MutableStateFlow<List<Place>>(emptyList())
    val scan = MutableStateFlow<Scan?>(null)
    val duplicates = MutableStateFlow<DuplicateReport?>(null)
    val scanCount = MutableStateFlow(0)
    val categories = MutableStateFlow<Map<Category, Usage>>(emptyMap())
    val folderSizes = MutableStateFlow<Map<Place, Usage>>(emptyMap())
    val apps = MutableStateFlow<List<InstalledApp>?>(null)
    private var loadingApps: Job? = null
    private var indexing: Job? = null

    private val live = LiveIndex(app, storage)
    val changes = MutableStateFlow(0)

    fun rescan(roots: List<Place>, hidden: Boolean) {
        val old = indexing
        old?.cancel()
        duplicates.value = null
        scan.value = null
        categories.value = emptyMap()
        folderSizes.value = emptyMap()
        scanCount.value = 0
        if (roots.isEmpty()) return
        indexing = viewModelScope.launch(Dispatchers.IO) {
            old?.join()
            val status: (Int) -> Unit = { scanCount.value = it }
            fun publish(found: Scan) {
                ensureActive()
                val folders = found.folderUsage()
                val groups = found.categoryUsage()
                ensureActive()
                folderSizes.value = folders
                categories.value = groups
                if (scan.value != found) duplicates.value = null
                scan.value = found
                changes.value++
            }
            if (roots.all { it.local }) live.watch(roots, hidden, status, ::publish)
            else publish(indexFolders(roots, hidden, status = status, list = storage::children))
        }
    }

    fun navigate(next: List<Place>) { saved["path"] = next.encoded() }

    fun refresh() {
        if (loadingApps?.isActive != true) loadingApps = viewModelScope.launch(Dispatchers.IO) {
            apps.value = runCatching { installedApps(getApplication()) }.getOrNull()
        }
        refreshing?.cancel()
        refreshing = viewModelScope.launch {
            try {
                val (mounted, readable, writable) = withContext(Dispatchers.IO) {
                    Triple(storage.device.roots(), storage.granted(), storage.editable())
                }
                volumes.value = mounted
                grants.value = readable
                editable.value = writable
                revision.value++
                live.check()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { messages.send("Couldn’t check folder access") }
        }
    }

    fun update(change: (Library) -> Library) {
        viewModelScope.launch {
            try { store.update(change) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { messages.send("Couldn’t save changes") }
        }
    }

    fun connect(uri: Uri, edit: Boolean) {
        if (connecting.value) return
        connecting.value = true
        viewModelScope.launch {
            var newlyGranted = false
            try {
                val tree = uri.toString()
                val base = Place(tree, DocumentsContract.getTreeDocumentId(uri), "")
                withContext(Dispatchers.IO) {
                    val known = tree in storage.granted()
                    storage.retain(uri, edit)
                    newlyGranted = !known
                }
                if (edit && tree !in withContext(Dispatchers.IO) { storage.editable() })
                    messages.send("This provider is available read-only")
                val root = base.copy(name = storage.stat(base).name)
                store.update { it.copy(roots = listOf(root) + it.roots.filterNot { old -> old.tree == tree }) }
                newlyGranted = false
                navigate(listOf(root))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { messages.send("Couldn’t add this folder. Try another location.") }
            finally {
                if (newlyGranted) withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { storage.release(uri) }
                }
                connecting.value = false
                refresh()
            }
        }
    }

    fun rename(choice: Choice, name: String) = operations.run("Renaming") {
        val current = storage.stat(choice.item)
        if (current != choice.doc) throw OperationFailure("Item changed. Refresh before renaming.")
        if (storage.children(choice.parent).any { it.name.equals(name, true) })
            throw OperationFailure("That name is already taken.")
        val renamed = operations.renameItem(choice.item, name)
        if (renamed.local && !choice.doc.directory) operations.gallery.changed(listOf(choice.item.id, renamed.id))
        store.update { old ->
            fun replace(items: List<Place>) = items.map { if (it.uri == choice.item.uri) renamed else it }
            old.copy(pins = replace(old.pins), recent = replace(old.recent))
        }
        operations.outcome.value = Outcome("Renamed to ${renamed.name}")
    }

    fun remove(place: Place) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (place.tree in storage.granted()) storage.release(Uri.parse(place.tree))
                }
                store.update { it.remove(place.tree) }
                navigate(emptyList())
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { messages.send("Couldn’t remove this shortcut") }
            finally { refresh() }
        }
    }

    suspend fun read(place: Place): Contents = try {
        Contents.Ready(storage.children(place))
    } catch (e: CancellationException) { throw e }
    catch (_: SecurityException) { Contents.Problem("Folder access was lost", true) }
    catch (_: FileNotFoundException) { Contents.Problem("This folder is no longer available") }
    catch (_: Exception) { Contents.Problem("Can’t load this folder. Check the connection and retry.") }

    suspend fun send(place: Place, share: Boolean, launch: (Intent) -> Unit) {
        try {
            if (place.tree !in withContext(Dispatchers.IO) { storage.granted() }) throw SecurityException()
            val file = storage.stat(place)
            if (file.directory) return
            val intent = documentIntent(place.uri, file.type, share)
            launch(intent)
            if (!share) update { it.record(place.copy(name = file.name)) }
        } catch (e: CancellationException) { throw e }
        catch (_: android.content.ActivityNotFoundException) { messages.send("No compatible app installed") }
        catch (_: SecurityException) { refresh(); messages.send("Access lost. Reconnect the folder.") }
        catch (_: Exception) { messages.send("File unavailable. Refresh the folder and try again.") }
    }
}
