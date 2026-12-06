package ma.smartgeo.app.call

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ma.smartgeo.app.data.CallApi
import ma.smartgeo.app.data.IncomingCall
import org.json.JSONException
import java.io.IOException

/** What the app shows for video calls. */
sealed interface CallUi {
    data object None : CallUi
    data class Ringing(val call: IncomingCall) : CallUi
    data class InCall(val call: IncomingCall) : CallUi
}

// Checks the server for a call from the admin (no Firebase, no WebSocket):
// - app open: every 3 s (IncomingCallHost, while the app is visible)
// - app in the background: at each pass of LocationService (20 s) → notification
object CallWatcher {

    private val _state = MutableStateFlow<CallUi>(CallUi.None)
    val state: StateFlow<CallUi> = _state.asStateFlow()

    /** Answer of the server; call = null means "nobody is calling". */
    private class Checked(val call: IncomingCall?)

    /** App visible: show "L'administrateur vous appelle", or hide it when the call is over (missed / cancelled). */
    suspend fun checkInForeground(context: Context) {
        val current = _state.value
        if (current is CallUi.InCall) return
        val call = (fetchIncoming() ?: return).call   // network problem: keep the current screen
        // compareAndSet: if the agent pressed Accepter / Refuser meanwhile, their choice wins
        when {
            call == null -> {
                if (current is CallUi.Ringing && _state.compareAndSet(current, CallUi.None)) CallNotifier.cancel(context)
            }
            current !is CallUi.Ringing || current.call.id != call.id -> {
                if (_state.compareAndSet(current, CallUi.Ringing(call))) {
                    CallNotifier.cancel(context)   // the full screen replaces the notification
                }
            }
            else -> {
                // same call still ringing: nothing to do
            }
        }
    }

    /** App in the background (LocationService): notification with ringtone, once per call. */
    suspend fun checkInBackground(context: Context) {
        if (_state.value != CallUi.None) return   // already on screen
        val call = fetchIncoming()?.call ?: return
        CallNotifier.showIncoming(context, call.id)
    }

    fun accepted(call: IncomingCall) {
        _state.value = CallUi.InCall(call)
    }

    /** Back to the previous screen (refused, ended, missed). */
    fun close(context: Context) {
        _state.value = CallUi.None
        CallNotifier.cancel(context)
    }

    /** null = network problem or unexpected answer (try again next time). */
    private suspend fun fetchIncoming(): Checked? = try {
        Checked(CallApi.incoming())
    } catch (e: IOException) {
        null
    } catch (e: JSONException) {
        null
    }
}
