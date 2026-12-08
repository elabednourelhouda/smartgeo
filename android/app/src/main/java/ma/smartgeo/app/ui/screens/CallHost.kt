package ma.smartgeo.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ma.smartgeo.app.call.CallUi
import ma.smartgeo.app.call.CallWatcher

private const val CALL_CHECK_MS = 1_000L   // app open: the phone rings within 1 s

/**
 * Video calls from the admin, above the whole app (called at the top of MainScreen).
 * Checks the server every second while the app is visible, and shows the incoming call or the call itself.
 * @return true while a call screen is shown (MainScreen then shows nothing else)
 */
@Composable
fun videoCallShown(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                CallWatcher.checkInForeground(context)
                delay(CALL_CHECK_MS)
            }
        }
    }

    val state by CallWatcher.state.collectAsState()
    when (val call = state) {
        CallUi.None -> return false
        is CallUi.Ringing -> IncomingCallScreen(call.call)
        is CallUi.InCall -> VideoCallScreen(call.call)
    }
    return true
}

/** Call screens: keep the screen on and show them above the lock screen (Android 8.1+). */
@Composable
internal fun CallWindowEffect() {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity?.setShowWhenLocked(true)
            activity?.setTurnScreenOn(true)
        }
        onDispose {
            view.keepScreenOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                activity?.setShowWhenLocked(false)
                activity?.setTurnScreenOn(false)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
