package com.example.runtime.data.run

import com.example.runtime.data.remote.RunPlan
import kotlinx.serialization.Serializable

@Serializable
data class RunSnapshot(
    val owner: String,
    val routeId: Int? = null,
    val temporaryRouteId: Int? = null,
    val groupId: Int? = null,
    val plan: RunPlan? = null,
    val isFree: Boolean = false,
    val startName: String = "",
    val distanceMeters: Double = 0.0,
    val elapsedSeconds: Long = 0L,
    val splitTimes: List<Long> = emptyList(),
    val offRouteCount: Int = 0,
    val offRouteSeconds: Long = 0L,
    val path: List<List<Double>> = emptyList(),
    val startedAtMillis: Long = 0L,
    val savedAtMillis: Long = 0L,
)

interface RunSnapshotStore {
    fun load(): RunSnapshot?
    fun save(snapshot: RunSnapshot)
    fun clear()
}

class InMemoryRunSnapshotStore : RunSnapshotStore {
    @Volatile
    private var snapshot: RunSnapshot? = null

    override fun load(): RunSnapshot? = snapshot

    override fun save(snapshot: RunSnapshot) {
        this.snapshot = snapshot
    }

    override fun clear() {
        snapshot = null
    }
}

class FileRunSnapshotStore(private val file: JsonFile) : RunSnapshotStore {
    override fun load(): RunSnapshot? = file.read(RunSnapshot.serializer())

    override fun save(snapshot: RunSnapshot) {
        file.write(RunSnapshot.serializer(), snapshot)
    }

    override fun clear() {
        file.delete()
    }
}
