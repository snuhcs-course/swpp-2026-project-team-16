package com.example.runtime

import android.app.Application
import com.example.runtime.data.push.Push
import com.example.runtime.data.remote.NetworkStatus
import com.example.runtime.data.run.PendingRuns
import com.example.runtime.data.run.RunStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.example.runtime.data.telemetry.Telemetry
import com.example.runtime.widget.HomeWidgets

class RunTimeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NetworkStatus.initialize(this)
        RunStorage.initialize(this)
        PendingRuns.uploader.start(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        Telemetry.initialize(this)
        Push.initialize(this)
        HomeWidgets.initialize(this)
    }
}
