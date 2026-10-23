package moe.studios.moedex.ui.common

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import moe.studios.moedex.core.model.Site
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** True when [url] is on a private network and Android hasn't let Moedex reach it yet. */
fun needsLocalNetworkPermission(context: Context, url: String?): Boolean {
    if (Build.VERSION.SDK_INT < 37 || url == null) return false
    val host = Site.normalizeUrl(url)?.toHttpUrlOrNull()?.host ?: return false
    return Site.isLocalHost(host) &&
        ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
}

/**
 * Returns a function that asks for local network access when an address needs it, then carries
 * on with what was asked either way: a refusal shows up as the request's own error.
 */
@Composable
fun rememberLocalNetworkGate(onResult: (granted: Boolean) -> Unit = {}): (url: String?, then: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onResult(granted)
        pending?.invoke()
        pending = null
    }
    return { url, then ->
        if (needsLocalNetworkPermission(context, url)) {
            pending = then
            launcher.launch(ACCESS_LOCAL_NETWORK)
        } else {
            then()
        }
    }
}
