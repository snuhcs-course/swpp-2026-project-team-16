package com.example.runtime.data.run

import android.content.Context
import android.util.AtomicFile
import com.example.runtime.data.remote.ApiClient
import kotlinx.serialization.KSerializer
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class JsonFile(path: File, private val executor: ExecutorService) {
    private val file = AtomicFile(path)

    fun <T> read(serializer: KSerializer<T>): T? = executor.submit<T?> {
        runCatching {
            ApiClient.json.decodeFromString(serializer, file.readFully().toString(Charsets.UTF_8))
        }.getOrNull()
    }.get()

    fun <T> write(serializer: KSerializer<T>, value: T) {
        executor.execute {
            val bytes = ApiClient.json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
            val stream = runCatching { file.startWrite() }.getOrNull() ?: return@execute
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
            }
        }
    }

    fun delete() {
        executor.execute { file.delete() }
    }
}

object RunStorage {
    @Volatile
    var snapshots: RunSnapshotStore = InMemoryRunSnapshotStore()
        private set

    @Volatile
    var pendingRuns: PendingRunQueue = InMemoryPendingRunQueue()
        private set

    fun initialize(context: Context) {
        val directory = context.applicationContext.filesDir
        val executor = Executors.newSingleThreadExecutor()
        snapshots = FileRunSnapshotStore(JsonFile(File(directory, "run_snapshot.json"), executor))
        pendingRuns = FilePendingRunQueue(JsonFile(File(directory, "pending_runs.json"), executor))
    }
}
