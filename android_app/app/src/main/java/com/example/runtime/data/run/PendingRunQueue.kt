package com.example.runtime.data.run

import android.util.Log
import com.example.runtime.data.remote.NetworkStatus
import com.example.runtime.data.remote.RecordRunRequest
import com.example.runtime.data.remote.TokenStore
import com.example.runtime.data.repository.CommunityRepository
import com.example.runtime.data.telemetry.Telemetry
import com.example.runtime.widget.HomeWidgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import retrofit2.HttpException

@Serializable
data class PendingRun(
    val owner: String,
    val request: RecordRunRequest,
    val queuedAtMillis: Long,
)

interface PendingRunQueue {
    fun all(): List<PendingRun>
    fun add(run: PendingRun)
    fun remove(clientId: String)
    fun clear()
}

open class InMemoryPendingRunQueue(initial: List<PendingRun> = emptyList()) : PendingRunQueue {
    private val runs = initial.toMutableList()

    @Synchronized
    override fun all(): List<PendingRun> = runs.sortedBy { it.queuedAtMillis }

    @Synchronized
    override fun add(run: PendingRun) {
        val clientId = run.request.clientId ?: return
        runs.removeAll { it.request.clientId == clientId }
        runs += run
        changed(runs.toList())
    }

    @Synchronized
    override fun remove(clientId: String) {
        if (runs.removeAll { it.request.clientId == clientId }) changed(runs.toList())
    }

    @Synchronized
    override fun clear() {
        runs.clear()
        changed(emptyList())
    }

    protected open fun changed(runs: List<PendingRun>) = Unit
}

class FilePendingRunQueue(private val file: JsonFile) : InMemoryPendingRunQueue(
    file.read(ListSerializer(PendingRun.serializer())).orEmpty(),
) {
    override fun changed(runs: List<PendingRun>) {
        if (runs.isEmpty()) file.delete() else file.write(ListSerializer(PendingRun.serializer()), runs)
    }
}

class PendingRunUploader(
    private val queue: () -> PendingRunQueue = { RunStorage.pendingRuns },
    private val upload: suspend (RecordRunRequest) -> Unit = { CommunityRepository().recordRun(it) },
    private val currentUser: () -> String? = { TokenStore.username },
    private val onUploaded: () -> Unit = HomeWidgets::requestRefresh,
) {
    private val mutex = Mutex()

    suspend fun uploadAll(): Int = mutex.withLock {
        val user = currentUser() ?: return@withLock 0
        val pending = queue()
        var uploaded = 0
        for (run in pending.all()) {
            if (run.owner != user) continue
            val clientId = run.request.clientId ?: continue
            try {
                upload(run.request)
                pending.remove(clientId)
                uploaded++
                Telemetry.track("run_session", "succeeded")
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (!isRejected(e.code())) break
                pending.remove(clientId)
                Log.w(TAG, "Dropped a queued run rejected with HTTP ${e.code()}")
                Telemetry.track("run_session", "failed", failureCategory = "validation")
            } catch (e: Exception) {
                break
            }
        }
        if (uploaded > 0) onUploaded()
        uploaded
    }

    fun start(scope: CoroutineScope, online: Flow<Boolean> = NetworkStatus.online): Job = scope.launch {
        online.filter { it }.collect { uploadAll() }
    }

    companion object {
        private const val TAG = "PendingRunUploader"

        fun isRejected(code: Int): Boolean = code in 400..499 && code !in RETRYABLE_CLIENT_ERRORS

        private val RETRYABLE_CLIENT_ERRORS = setOf(401, 403, 408, 429)
    }
}

object PendingRuns {
    val uploader = PendingRunUploader()
}
