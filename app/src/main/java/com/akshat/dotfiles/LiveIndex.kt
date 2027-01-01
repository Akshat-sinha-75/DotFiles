package com.akshat.dotfiles

import android.content.Context
import android.os.FileObserver
import android.util.AtomicFile
import java.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

// Directory snapshots are private, disposable and never included in backups.
class LiveIndex(context: Context, private val storage: TreeStorage) {
    private val cache = AtomicFile(context.noBackupFilesDir.resolve("directories-v2"))
    private val dirty = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    fun check() { wake.trySend(Unit) }

    private fun load(stamps: MutableMap<String,Long>): MutableMap<String, List<Document>> {
        val data = linkedMapOf<String, List<Document>>()
        try {
            DataInputStream(cache.openRead().buffered()).use { input ->
                repeat(input.readInt()) {
                    val parent = input.readUTF()
                    stamps[parent] = input.readLong()
                    data[parent] = List(input.readInt()) {
                        val name = input.readUTF()
                        Document(File(parent,name).path, name, input.readUTF(),
                            input.readLong().takeIf { it >= 0 }, input.readLong(), input.readInt())
                    }
                }
            }
        } catch (_: IOException) { data.clear() }
        return data
    }

    @Synchronized private fun save(data: Map<String,List<Document>>, stamps: Map<String,Long>) {
        val file = cache.startWrite()
        try {
            val out = DataOutputStream(file.buffered())
            out.writeInt(data.size)
            data.forEach { (path, docs) ->
                out.writeUTF(path)
                out.writeLong(stamps[path] ?: -1L)
                out.writeInt(docs.size)
                docs.forEach {
                    out.writeUTF(it.name)
                    out.writeUTF(it.type)
                    out.writeLong(it.size ?: -1)
                    out.writeLong(it.modified ?: 0)
                    out.writeInt(it.flags)
                }
            }
            out.flush()
            cache.finishWrite(file)
        } catch (e: IOException) { cache.failWrite(file) }
    }

    @Suppress("DEPRECATION")
    suspend fun watch(roots: List<Place>, hidden: Boolean, progress: (Int)->Unit, publish: (Scan)->Unit) {
        val stamps = mutableMapOf<String, Long>()
        val snapshots = load(stamps)
        val observers = mutableMapOf<String, FileObserver>()
        val parents = linkedMapOf<String, Place>()
        val mask = FileObserver.MODIFY or FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_FROM or
            FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE or FileObserver.ATTRIB or FileObserver.DELETE_SELF
        fun observe(path: String) {
            observers.getOrPut(path) {
                object : FileObserver(path, mask) {
                    override fun onEvent(event: Int, name: String?) {
                        dirty.add(path)
                        check()
                    }
                }.also { it.startWatching() }
            }
        }
        suspend fun snapshot(): Scan {
            parents.clear()
            val scan = indexFolders(roots, hidden, status = progress) { parent ->
                parents[parent.id] = parent
                snapshots[parent.id] ?: run {
                    observe(parent.id)
                    val stamp = File(parent.id).lastModified()
                    storage.device.children(parent, roots).also {
                        snapshots[parent.id] = it
                        stamps[parent.id] = stamp
                    }
                }
            }
            return scan
        }
        try {
            val priorCount = snapshots.size
            publish(snapshot())
            if (priorCount != snapshots.size) runCatching { save(snapshots, stamps) }
            var reconcile = true
            
            while (true) {
                currentCoroutineContext().ensureActive()
                if (!reconcile) {
                    val event = withTimeoutOrNull(60000L) { wake.receive() }
                    if (event != null) delay(180)
                    reconcile = event == null || dirty.isEmpty()
                }
                var changed = false
                for (path in parents.keys.toList()) {
                    currentCoroutineContext().ensureActive()
                    observe(path)
                    val docs = snapshots[path]
                    val signalled = dirty.remove(path)
                    if (!signalled && !reconcile) continue
                    val stamp = File(path).lastModified()
                    val previous = stamps.put(path, stamp)
                    // After process death compare metadata, never re-enumerate unchanged trees.
                    val stale = signalled || stamp != previous ||
                        (docs != null && docs.any { !it.directory && File(it.id).let { f ->
                            f.lastModified() != it.modified || f.length() != it.size
                        } })
                    if (stale) {
                        snapshots.remove(path)
                        changed = true
                    }
                }
                if (changed) {
                    val result = snapshot()
                    snapshots.keys.retainAll(parents.keys)
                    stamps.keys.retainAll(parents.keys)
                    for (key in observers.keys.toList()) if (key !in parents) observers.remove(key)?.stopWatching()
                    publish(result)
                    runCatching { save(snapshots, stamps) }
                }
                reconcile = false
            }
        } finally { observers.values.forEach { it.stopWatching() } }
    }
}
