package com.example.runtime.data.share

import android.content.Intent
import com.example.runtime.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ShareTarget {
    data class Route(val token: String) : ShareTarget
    data class Community(val sharedRouteId: Int) : ShareTarget
}

object ShareLinks {
    private const val APP_SCHEME = "runtime"
    private const val ROUTE_SEGMENT = "r"
    private const val COMMUNITY_SEGMENT = "s"
    private val TOKEN = Regex("[A-Za-z0-9_-]{1,32}")

    fun url(path: String, baseUrl: String = BuildConfig.BASE_URL): String =
        baseUrl.trimEnd('/') + "/" + path.trimStart('/')

    fun communityUrl(sharedRouteId: Int, baseUrl: String = BuildConfig.BASE_URL): String =
        url("$COMMUNITY_SEGMENT/$sharedRouteId", baseUrl)

    fun parse(scheme: String?, host: String?, pathSegments: List<String>): ShareTarget? {
        val segments = when (scheme?.lowercase()) {
            APP_SCHEME -> listOfNotNull(host) + pathSegments
            "http", "https" -> pathSegments
            else -> return null
        }
        val value = segments.getOrNull(1) ?: return null
        return when (segments.firstOrNull()) {
            ROUTE_SEGMENT -> value.takeIf { TOKEN.matches(it) }?.let(ShareTarget::Route)
            COMMUNITY_SEGMENT -> value.toIntOrNull()?.takeIf { it > 0 }?.let(ShareTarget::Community)
            else -> null
        }
    }

    fun fromIntent(intent: Intent?): ShareTarget? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        return parse(uri.scheme, uri.host, uri.pathSegments.orEmpty())
    }
}

object ShareLinkNavigation {
    private val mutableTarget = MutableStateFlow<ShareTarget?>(null)
    val target: StateFlow<ShareTarget?> = mutableTarget.asStateFlow()

    fun open(target: ShareTarget) {
        mutableTarget.value = target
    }

    fun consume() {
        mutableTarget.value = null
    }
}
