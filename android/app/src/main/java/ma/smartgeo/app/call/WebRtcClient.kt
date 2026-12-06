package ma.smartgeo.app.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.HardwareVideoEncoderFactory
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** What the admin is sending: false = the admin turned off the camera / micro. */
data class RemoteMedia(val camera: Boolean = true, val mic: Boolean = true)

// Native WebRTC for one call (stream-webrtc-android library).
// "Non-trickle" ICE like the web admin: the answer is sent only once all the ICE candidates
// are inside it (or after 3 s), in one REST request.
//
// Threads: creating and freeing the camera, the connection and the native objects can take
// seconds. All of it runs on ONE dedicated thread (in order), never on the main thread:
// otherwise Android shows "L'appli ne répond pas" (ANR) and kills the app.
// Create it when the call screen opens, call release() when it closes.
//
// Camera / micro on-off: sent at once through the "state" data channel created by the admin
// ({"camera":false}, {"mic":true}); track.setEnabled() stays as the fallback.
// Lock rule: never call a WebRTC method while holding the lock (WebRTC runs some of them on its own
// thread, which may itself be waiting for the lock: the app would freeze).
class WebRtcClient(context: Context) {

    companion object {
        private const val STUN_SERVER = "stun:stun.l.google.com:19302"
        // Same network (hotspot / Wi-Fi): the "host" candidates are enough. 1 s max when we have some,
        // 3 s max only when there is none yet.
        private const val ICE_HOST_WAIT_MS = 1000L
        private const val ICE_GATHERING_TIMEOUT_MS = 3000L
        private const val CAPTURE_WIDTH = 640
        private const val CAPTURE_HEIGHT = 480
        private const val CAPTURE_FPS = 24
        private const val STREAM_ID = "smartgeo"
        private const val TAG = "SmartGeoCall"   // timings: adb logcat -s SmartGeoCall

        @Volatile
        private var initialized = false

        /** Video codecs the phone encodes in hardware (H264, VP8...), read once. */
        @Volatile
        private var hardwareCodecs: Set<String>? = null

        /** Loads the native library once per app start. */
        @Synchronized
        private fun initialize(context: Context) {
            if (initialized) return
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).createInitializationOptions()
            )
            initialized = true
        }

        @Synchronized
        private fun hardwareCodecs(): Set<String> = hardwareCodecs
            ?: HardwareVideoEncoderFactory(null, true, true).supportedCodecs
                .map { it.name.uppercase(Locale.ROOT) }.toSet()
                .also { hardwareCodecs = it }

        /**
         * While the phone rings (background thread): loads WebRTC and reads the hardware codecs,
         * without the camera or the micro. "Accepter" then starts faster. Safe to call several times.
         */
        fun warmUp(context: Context) {
            initialize(context)
            hardwareCodecs()
        }
    }

    private val appContext = context.applicationContext
    private val openedAt = SystemClock.elapsedRealtime()   // "Accepter" pressed (screen opened)
    private val hostCandidates = AtomicInteger()
    private val otherCandidates = AtomicInteger()

    /** One line per step in the phone log, in ms since "Accepter": shows where the time goes. */
    fun logStep(step: String) {
        Log.i(TAG, "+${SystemClock.elapsedRealtime() - openedAt} ms · $step")
    }
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "SmartGeoWebRtc") }
    private val webrtc = executor.asCoroutineDispatcher()

    /** Created right away (fast): the renderers need its context to draw the videos. */
    private val eglBase: EglBase = EglBase.create()
    val eglContext: EglBase.Context get() = eglBase.eglBaseContext

    // Everything below is created and freed on the WebRTC thread only
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null
    private var capturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var audioSource: AudioSource? = null
    private var peer: PeerConnection? = null
    private val audio = CallAudio(appContext)

    // Shared between threads
    @Volatile
    private var localVideo: VideoTrack? = null
    @Volatile
    private var localAudio: AudioTrack? = null
    private var remoteVideo: VideoTrack? = null   // guarded by synchronized(this)
    private var localSink: VideoSink? = null      // guarded by synchronized(this)
    private var remoteSink: VideoSink? = null     // guarded by synchronized(this)
    @Volatile
    private var stateChannel: DataChannel? = null
    @Volatile
    private var cameraOn = true
    @Volatile
    private var micOn = true

    private val _remoteMedia = MutableStateFlow(RemoteMedia())
    /** The admin's camera / micro, updated instantly by the data channel. */
    val remoteMedia: StateFlow<RemoteMedia> = _remoteMedia.asStateFlow()

    @Volatile
    private var released = false
    private var gatheringDone = CompletableDeferred<Unit>()

    private val _connection = MutableStateFlow(PeerConnection.PeerConnectionState.NEW)
    /** NEW → CONNECTING → CONNECTED, or FAILED / DISCONNECTED. */
    val connection: StateFlow<PeerConnection.PeerConnectionState> = _connection.asStateFlow()

    @Volatile
    var frontCamera = true
        private set

    // ===== Signaling =====

    /**
     * Starts the camera and the micro, accepts the admin's offer and returns the complete answer
     * (SDP with the ICE candidates) to send with PUT /api/calls/{id}/answer.
     */
    suspend fun answer(offerSdp: String): String = withContext(webrtc) {
        checkAlive()
        val pcFactory = createFactory()
        logStep("WebRTC prêt")
        startMedia(pcFactory)
        audio.start()
        logStep("caméra + micro prêts")

        val iceServer = PeerConnection.IceServer.builder(STUN_SERVER).createIceServer()
        val config = PeerConnection.RTCConfiguration(listOf(iceServer)).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        gatheringDone = CompletableDeferred()
        val pc = pcFactory.createPeerConnection(config, observer)
            ?: throw IOException("Impossible de préparer l'appel vidéo.")
        peer = pc
        localAudio?.let { pc.addTrack(it, listOf(STREAM_ID)) }
        localVideo?.let { pc.addTrack(it, listOf(STREAM_ID)) }

        pc.setDescription(SessionDescription(SessionDescription.Type.OFFER, offerSdp), remote = true)
        checkAlive()
        preferHardwareCodec(pc, pcFactory)
        val answer = pc.createAnswerSdp()
        checkAlive()
        pc.setDescription(answer, remote = false)
        checkAlive()
        logStep("réponse créée, collecte des candidats ICE…")
        withTimeoutOrNull(ICE_HOST_WAIT_MS) { gatheringDone.await() }
        if (hostCandidates.get() == 0) {
            withTimeoutOrNull(ICE_GATHERING_TIMEOUT_MS - ICE_HOST_WAIT_MS) { gatheringDone.await() }
        }
        checkAlive()
        logStep("candidats ICE : $hostCandidates hôte(s), $otherCandidates autre(s)")
        (pc.localDescription ?: answer).description
    }

    /**
     * Puts first the video codec this phone encodes in hardware (H264, else VP8): smoother video, less
     * battery. Our answer decides the codec of both directions. Without hardware codec (emulator):
     * WebRTC's default order. On any refusal, the default order stays.
     */
    private fun preferHardwareCodec(pc: PeerConnection, pcFactory: PeerConnectionFactory) {
        val hardware = hardwareCodecs()
        val preferred = listOf("H264", "VP8").firstOrNull { it in hardware }
        if (preferred == null) {
            logStep("codec vidéo : ordre par défaut (pas d'encodeur matériel)")
            return
        }
        val codecs = pcFactory.getRtpReceiverCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO).codecs
            .sortedBy { if (it.name.equals(preferred, ignoreCase = true)) 0 else 1 }   // stable: the rest keeps its order
        try {
            pc.transceivers
                .filter { it.mediaType == MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO }
                .forEach { it.setCodecPreferences(codecs) }
            logStep("codec vidéo préféré : $preferred (matériel)")
        } catch (e: IllegalStateException) {
            logStep("codec vidéo : ordre par défaut ($e)")
        }
    }

    /** The screen closed meanwhile: stop here, release() frees everything. */
    private fun checkAlive() {
        if (released) throw CancellationException("Appel fermé")
    }

    private fun createFactory(): PeerConnectionFactory {
        initialize(appContext)
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm
        return PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
            .also { factory = it }
    }

    private fun startMedia(pcFactory: PeerConnectionFactory) {
        val micSource = pcFactory.createAudioSource(MediaConstraints())
        audioSource = micSource
        val micTrack = pcFactory.createAudioTrack("audio0", micSource)

        var cameraTrack: VideoTrack? = null
        val enumerator: CameraEnumerator =
            if (Camera2Enumerator.isSupported(appContext)) Camera2Enumerator(appContext) else Camera1Enumerator(true)
        val names = enumerator.deviceNames
        val name = names.firstOrNull { enumerator.isFrontFacing(it) } ?: names.firstOrNull()
        val cameraCapturer = name?.let { enumerator.createCapturer(it, null) }
        if (name != null && cameraCapturer != null) {   // no camera: audio only
            frontCamera = enumerator.isFrontFacing(name)
            val helper = SurfaceTextureHelper.create("SmartGeoCamera", eglBase.eglBaseContext)
            val source = pcFactory.createVideoSource(cameraCapturer.isScreencast)
            cameraCapturer.initialize(helper, appContext, source.capturerObserver)
            cameraCapturer.startCapture(CAPTURE_WIDTH, CAPTURE_HEIGHT, CAPTURE_FPS)
            source.adaptOutputFormat(CAPTURE_WIDTH, CAPTURE_HEIGHT, CAPTURE_FPS)   // 640x480, 24 images/s max
            capturer = cameraCapturer
            textureHelper = helper
            videoSource = source
            cameraTrack = pcFactory.createVideoTrack("video0", source)
        }
        setLocalTracks(micTrack, cameraTrack)
    }

    private fun setLocalTracks(micTrack: AudioTrack, cameraTrack: VideoTrack?) {
        localAudio = micTrack
        localVideo = cameraTrack
        // Buttons pressed while the call was starting
        micTrack.setEnabled(micOn)
        cameraTrack?.setEnabled(cameraOn)
        val sink = synchronized(this) { localSink }
        sink?.let { cameraTrack?.addSink(it) }
    }

    // WebRTC answers with callbacks: turned into suspend functions (cancelled if the screen closes)
    private suspend fun PeerConnection.setDescription(sdp: SessionDescription, remote: Boolean): Unit =
        suspendCancellableCoroutine { cont ->
            val callback = object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) = Unit
                override fun onCreateFailure(error: String?) = Unit
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resumeWith(Result.success(Unit))
                }
                override fun onSetFailure(error: String?) {
                    if (cont.isActive) cont.resumeWith(Result.failure(IOException("Description refusée : $error")))
                }
            }
            if (remote) setRemoteDescription(callback, sdp) else setLocalDescription(callback, sdp)
        }

    private suspend fun PeerConnection.createAnswerSdp(): SessionDescription =
        suspendCancellableCoroutine { cont ->
            createAnswer(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription) {
                    if (cont.isActive) cont.resumeWith(Result.success(description))
                }
                override fun onCreateFailure(error: String?) {
                    if (cont.isActive) cont.resumeWith(Result.failure(IOException("Réponse impossible : $error")))
                }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            }, MediaConstraints())
        }

    private val observer = object : PeerConnection.Observer {
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gatheringDone.complete(Unit)
        }

        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState) {
            logStep("connexion $newState")
            if (!released) _connection.value = newState
        }

        override fun onTrack(transceiver: RtpTransceiver) {
            (transceiver.receiver.track() as? VideoTrack)?.let { onRemoteVideo(it) }
        }

        /** The "state" channel created by the admin's browser. */
        override fun onDataChannel(channel: DataChannel) {
            if (released) {
                channel.dispose()
                return
            }
            stateChannel = channel
            channel.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) = Unit

                override fun onStateChange() {
                    // Open: the admin learns our state right away (e.g. camera already off)
                    if (channel.state() == DataChannel.State.OPEN) sendState()
                }

                override fun onMessage(buffer: DataChannel.Buffer) {
                    if (!buffer.binary) onStateMessage(buffer.data)
                }
            })
            if (channel.state() == DataChannel.State.OPEN) sendState()
        }

        // Not used (non-trickle ICE, one audio + one video track)
        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceCandidate(candidate: IceCandidate) {
            if (candidate.sdp.contains(" typ host")) hostCandidates.incrementAndGet() else otherCandidates.incrementAndGet()
        }

        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    // ===== Data channel: camera / micro state, both ways =====

    /** {"camera":false,"mic":true} from the admin → shown at once by the call screen. */
    private fun onStateMessage(data: ByteBuffer) {
        val bytes = ByteArray(data.remaining())
        data.get(bytes)
        try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val current = _remoteMedia.value
            _remoteMedia.value = RemoteMedia(
                camera = if (json.has("camera")) json.getBoolean("camera") else current.camera,
                mic = if (json.has("mic")) json.getBoolean("mic") else current.mic
            )
        } catch (e: JSONException) {
            // not our JSON: ignore it
        }
    }

    /** Tells the admin whether our camera and micro are on (nothing happens if the channel is not open). */
    private fun sendState() {
        val channel = stateChannel ?: return
        if (released || channel.state() != DataChannel.State.OPEN) return
        val json = JSONObject().put("camera", cameraOn).put("mic", micOn).toString()
        channel.send(DataChannel.Buffer(ByteBuffer.wrap(json.toByteArray(Charsets.UTF_8)), false))
    }

    // ===== Videos on screen + buttons (main thread) =====

    fun showLocalVideo(sink: VideoSink) {
        synchronized(this) {
            if (released) return
            localSink = sink
        }
        localVideo?.addSink(sink)
    }

    /** The admin's video: drawn as soon as it arrives. */
    fun showRemoteVideo(sink: VideoSink) {
        val track = synchronized(this) {
            if (released) return
            remoteSink = sink
            remoteVideo
        }
        track?.addSink(sink)
    }

    private fun onRemoteVideo(track: VideoTrack) {
        val sink = synchronized(this) {
            if (released) return
            remoteVideo = track
            remoteSink
        }
        sink?.let { track.addSink(it) }
    }

    /** Main thread (button). Instant for the admin thanks to the data channel; setEnabled() is the fallback. */
    fun setMicrophoneOn(on: Boolean) {
        if (released) return
        micOn = on
        localAudio?.setEnabled(on)
        sendState()
    }

    /** Main thread (button). Camera off = the admin sees our initials (and receives black images). */
    fun setCameraOn(on: Boolean) {
        if (released) return
        cameraOn = on
        localVideo?.setEnabled(on)
        sendState()
    }

    /** Front ↔ back camera. [onDone] receives true when the new camera is the front one (mirror the preview). */
    fun switchCamera(onDone: (Boolean) -> Unit) {
        if (released) return
        executor.execute {
            if (released) return@execute
            capturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) {
                    frontCamera = isFrontCamera
                    onDone(isFrontCamera)
                }

                override fun onCameraSwitchError(errorDescription: String?) {
                    // only one camera: nothing changes
                }
            })
        }
    }

    // ===== End =====

    /**
     * Called by the screen when it closes (main thread): returns at once.
     * The videos are unplugged right now; camera, micro, connection and native objects
     * are freed on the WebRTC thread, after any step still running there. Safe to call twice.
     */
    fun release() {
        val remote: Pair<VideoTrack?, VideoSink?>
        val localSinkToRemove: VideoSink?
        synchronized(this) {
            if (released) return
            released = true
            remote = remoteVideo to remoteSink
            localSinkToRemove = localSink
            remoteSink = null
            localSink = null
            remoteVideo = null
        }
        val channel = stateChannel
        val camera = localVideo
        stateChannel = null
        localVideo = null
        localAudio = null
        // No more frames to the renderers (Compose frees them with the screen)
        remote.second?.let { remote.first?.removeSink(it) }
        localSinkToRemove?.let { camera?.removeSink(it) }
        gatheringDone.complete(Unit)
        executor.execute {
            // The data channel goes before the connection (same order as the WebRTC sample app)
            channel?.unregisterObserver()
            channel?.dispose()
            freeNativeObjects()
        }
        executor.shutdown()   // the thread ends after this last job
    }

    /** WebRTC thread: same order as the WebRTC sample app (tracks are freed with the connection). */
    private fun freeNativeObjects() {
        peer?.dispose()
        peer = null
        try {
            capturer?.stopCapture()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        capturer?.dispose()
        capturer = null
        videoSource?.dispose()
        videoSource = null
        audioSource?.dispose()
        audioSource = null
        textureHelper?.dispose()
        textureHelper = null
        factory?.dispose()
        factory = null
        audioDeviceModule?.release()
        audioDeviceModule = null
        eglBase.release()
        audio.stop()
    }
}

/** Call sound on the loudspeaker (like a video call), restored at the end. */
private class CallAudio(context: Context) {

    private val manager = context.getSystemService(AudioManager::class.java)
    private var previousMode = AudioManager.MODE_NORMAL
    private var started = false

    fun start() {
        previousMode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.availableCommunicationDevices
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { manager.setCommunicationDevice(it) }
        } else {
            @Suppress("DEPRECATION")
            manager.isSpeakerphoneOn = true
        }
        started = true
    }

    fun stop() {
        if (!started) return
        started = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            manager.isSpeakerphoneOn = false
        }
        manager.mode = previousMode
    }
}
