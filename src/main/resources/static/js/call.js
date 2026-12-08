// ===== Video call: the admin (this page) calls an agent (Android app) =====
// WebRTC without WebSocket ("non-trickle" ICE): the browser waits until all its ICE candidates
// are gathered, sends its complete offer by REST, then checks every second for the agent's answer.
// Used on the Messagerie page (#chat-video button) and on the map (button added to each popup).
// Everything is inside this function so nothing clashes with the page's own script.
(() => {
    'use strict';

    const ICE_SERVERS = [{ urls: 'stun:stun.l.google.com:19302' }];
    const ICE_HOST_WAIT_MS = 1000;           // same network: the "host" candidates are enough (1 s max)
    const ICE_GATHERING_TIMEOUT_MS = 3000;   // no candidate at all yet: send the offer anyway after 3 s
    const RING_POLL_MS = 500;                // ringing / connecting: check the answer every 500 ms
    const POLL_MS = 1000;                    // during the call: check the status every second
    const VIDEO_WAIT_MS = 4000;              // connected but no image after 4 s: show the video area anyway
    // 640x480, 24 images/s max: arrives fast and stays smooth (like the phone)
    const MEDIA = { audio: true, video: { width: { ideal: 640 }, height: { ideal: 480 }, frameRate: { ideal: 24, max: 24 } } };
    const AUTO_CLOSE_MS = 4000;              // the end message stays 4 s

    const MEDIA_ERRORS = {
        NotAllowedError: 'Autorisez la caméra et le micro dans le navigateur pour appeler.',
        NotFoundError: 'Aucune caméra ou aucun micro détecté sur cet ordinateur.',
        NotReadableError: 'La caméra ou le micro est déjà utilisé par une autre application.'
    };
    const END_MESSAGES = {
        REFUSED: "L'agent a refusé l'appel.",
        MISSED: 'Pas de réponse.',
        ENDED: 'Appel terminé.'
    };

    const MIC = { icon: 'bi-mic', iconOff: 'bi-mic-mute', label: 'Couper le micro', labelOff: 'Réactiver le micro' };
    const CAM = {
        icon: 'bi-camera-video', iconOff: 'bi-camera-video-off',
        label: 'Couper la caméra', labelOff: 'Réactiver la caméra'
    };

    let ui = null;            // overlay elements, created on the first call
    let busy = false;         // a call is being prepared or running
    let attempt = 0;          // changes at each end: a slow step of an old call stops by itself
    let pc = null;            // RTCPeerConnection
    let localStream = null;
    let channel = null;       // RTCDataChannel "state": camera / micro on-off, instantly (track.enabled stays as fallback)
    let callId = null;        // id on the server, null when no call is running
    let answered = false;     // the agent's answer was applied
    let pollTimer = null;
    let clockTimer = null;
    let closeTimer = null;
    let acceptedAt = null;    // performance.now() when the agent's answer arrived (timings in the console)

    /** Last resort for a background promise: the error goes to the console, the page keeps working. */
    function logError(error) {
        console.warn('Appel vidéo :', error?.message || error);
    }

    // ===== Server =====

    // CSRF security code, required by the server for POST / PUT
    function jsonHeaders() {
        const headers = { 'Content-Type': 'application/json' };
        const token = document.querySelector('meta[name="_csrf"]')?.content;
        const header = document.querySelector('meta[name="_csrf_header"]')?.content;
        if (token && header) headers[header] = token;
        return headers;
    }

    async function api(method, url, body) {
        const options = { method, headers: jsonHeaders() };
        if (body !== undefined) options.body = JSON.stringify(body);
        const response = await fetch(url, options);
        if (!response.ok) {
            let message = response.status === 403 ? 'Session expirée : reconnectez-vous.' : `Erreur ${response.status}`;
            try {
                const data = await response.json();
                if (data.message) message = data.message;
            } catch {
                // the answer was not JSON: keep the generic message
            }
            throw new Error(message);
        }
        return response.json();
    }

    // ===== Overlay =====

    function button(className, icon, label) {
        const b = document.createElement('button');
        b.type = 'button';
        b.className = `sg-call-btn ${className}`;
        b.title = label;
        b.setAttribute('aria-label', label);
        b.innerHTML = `<i class="bi ${icon}"></i>`;
        return b;
    }

    function buildOverlay() {
        const root = document.createElement('div');
        root.className = 'sg-call d-none';
        root.setAttribute('role', 'dialog');
        root.setAttribute('aria-modal', 'true');
        root.setAttribute('aria-label', 'Appel vidéo');
        root.innerHTML = `
            <div class="sg-call-box">
                <video class="sg-call-remote" autoplay playsinline></video>
                <div class="sg-call-info">
                    <span class="sg-call-avatar"></span>
                    <div class="sg-call-name"></div>
                    <div class="sg-call-status" aria-live="polite"></div>
                </div>
                <div class="sg-call-clock d-none"></div>
                <div class="sg-call-remote-off">
                    <span class="sg-call-avatar sg-call-off-avatar"></span>
                    <span class="sg-call-off-text"><i class="bi bi-camera-video-off"></i> Caméra coupée</span>
                </div>
                <span class="sg-call-remote-mic" title="Micro de l'agent coupé" aria-label="Micro de l'agent coupé"><i class="bi bi-mic-mute-fill"></i></span>
                <video class="sg-call-local" autoplay playsinline muted></video>
                <div class="sg-call-controls"></div>
                <div class="sg-call-end d-none"></div>
            </div>`;
        const controls = root.querySelector('.sg-call-controls');
        const mic = button('sg-call-mic', MIC.icon, MIC.label);
        const cam = button('sg-call-cam', CAM.icon, CAM.label);
        const hang = button('sg-call-hang', 'bi-telephone-x', 'Raccrocher');
        controls.append(mic, cam, hang);

        const close = document.createElement('button');
        close.type = 'button';
        close.className = 'sg-call-close';
        close.textContent = 'Fermer';
        const endBox = root.querySelector('.sg-call-end');
        endBox.innerHTML = '<p class="sg-call-end-text"></p>';
        endBox.append(close);

        root.querySelector('.sg-call-remote').addEventListener('loadeddata', () => {
            logStep("première image de l'agent affichée");
            showVideo();
        });
        mic.addEventListener('click', () => toggleTrack('audio', mic, MIC));
        cam.addEventListener('click', () => toggleTrack('video', cam, CAM));
        hang.addEventListener('click', () => { hangUp().catch(logError); });
        close.addEventListener('click', hideOverlay);
        document.body.append(root);

        return {
            root, mic, cam, endBox, close,
            remote: root.querySelector('.sg-call-remote'),
            offAvatar: root.querySelector('.sg-call-off-avatar'),
            local: root.querySelector('.sg-call-local'),
            avatar: root.querySelector('.sg-call-avatar'),
            name: root.querySelector('.sg-call-name'),
            status: root.querySelector('.sg-call-status'),
            clock: root.querySelector('.sg-call-clock'),
            endText: root.querySelector('.sg-call-end-text'),
            controls
        };
    }

    // phase: "ringing" (waiting), "connecting" (accepted, waiting for the first image),
    // "active" (video running), "ended" (message + Fermer)
    function setPhase(phase, status) {
        ui.root.dataset.phase = phase;
        ui.status.textContent = status || '';
    }

    function showOverlay(userName) {
        if (!ui) ui = buildOverlay();
        clearTimeout(closeTimer);
        ui.name.textContent = userName;
        ui.avatar.textContent = userName.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase();
        ui.offAvatar.textContent = ui.avatar.textContent;
        showRemoteState({ camera: true, mic: true });
        ui.endBox.classList.add('d-none');
        ui.controls.classList.remove('d-none');
        ui.clock.classList.add('d-none');
        setToggle(ui.mic, MIC, false);
        setToggle(ui.cam, CAM, false);
        ui.root.classList.remove('d-none');
    }

    function hideOverlay() {
        clearTimeout(closeTimer);
        if (ui) ui.root.classList.add('d-none');
    }

    function setToggle(btn, look, off) {
        const label = off ? look.labelOff : look.label;
        btn.classList.toggle('is-off', off);
        btn.setAttribute('aria-pressed', String(off));
        btn.title = label;
        btn.setAttribute('aria-label', label);
        btn.querySelector('i').className = `bi ${off ? look.iconOff : look.icon}`;
    }

    function toggleTrack(kind, btn, look) {
        if (!localStream) return;
        const tracks = kind === 'audio' ? localStream.getAudioTracks() : localStream.getVideoTracks();
        const off = !btn.classList.contains('is-off');
        tracks.forEach(t => { t.enabled = !off; });   // fallback: the agent sees it after a few seconds
        setToggle(btn, look, off);
        sendState();                                  // instant, through the data channel
    }

    // ===== Data channel: camera / micro state, both ways =====

    /** Tells the agent whether our camera and micro are on: {"camera":true,"mic":false} */
    function sendState() {
        if (channel?.readyState !== 'open' || !localStream) return;
        const on = tracks => tracks.length > 0 && tracks.every(t => t.enabled);
        channel.send(JSON.stringify({ camera: on(localStream.getVideoTracks()), mic: on(localStream.getAudioTracks()) }));
    }

    function onStateMessage(event) {
        try {
            const state = JSON.parse(event.data);
            showRemoteState({
                camera: typeof state.camera === 'boolean' ? state.camera : !ui.root.classList.contains('remote-camera-off'),
                mic: typeof state.mic === 'boolean' ? state.mic : !ui.root.classList.contains('remote-mic-off')
            });
        } catch {
            // not our JSON: ignore it
        }
    }

    /** Camera off → the agent's initials instead of the frozen image; micro off → small badge. */
    function showRemoteState(state) {
        ui.root.classList.toggle('remote-camera-off', !state.camera);
        ui.root.classList.toggle('remote-mic-off', !state.mic);
    }

    function openChannel(peer) {
        channel = peer.createDataChannel('state', { ordered: true });
        channel.addEventListener('open', sendState);   // the agent learns our state as soon as it is connected
        channel.addEventListener('message', onStateMessage);
    }

    function startClock() {
        const start = Date.now();
        ui.clock.classList.remove('d-none');
        const tick = () => {
            const s = Math.floor((Date.now() - start) / 1000);
            ui.clock.textContent = `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
        };
        tick();
        clockTimer = setInterval(tick, 1000);
    }

    /** Console line per step, in ms since the agent's answer arrived: shows where the time goes. */
    function logStep(step) {
        if (acceptedAt !== null) console.info(`Appel vidéo : +${Math.round(performance.now() - acceptedAt)} ms · ${step}`);
    }

    // ===== WebRTC =====

    // Non-trickle ICE: wait until every candidate is in the description, or 1 s once we have
    // a "host" candidate (enough on the same network), or 3 s when there is none.
    function waitForIceGathering(peer) {
        if (peer.iceGatheringState === 'complete') return Promise.resolve();
        return new Promise(resolve => {
            let hosts = 0;
            const hostTimer = setTimeout(() => { if (hosts > 0) done(); }, ICE_HOST_WAIT_MS);
            const timer = setTimeout(done, ICE_GATHERING_TIMEOUT_MS);
            function onCandidate(event) {
                if (event.candidate?.type === 'host') hosts++;
            }
            function check() {
                if (peer.iceGatheringState === 'complete') done();
            }
            function done() {
                clearTimeout(hostTimer);
                clearTimeout(timer);
                peer.removeEventListener('icecandidate', onCandidate);
                peer.removeEventListener('icegatheringstatechange', check);
                resolve();
            }
            peer.addEventListener('icecandidate', onCandidate);
            peer.addEventListener('icegatheringstatechange', check);
        });
    }

    /** Agent's first image (or fallback): the video replaces "Connexion en cours…". */
    function showVideo() {
        if (pc && ui.root.dataset.phase === 'connecting') setPhase('active', '');
    }

    function onConnectionState() {
        if (!pc) return;
        logStep('connexion ' + pc.connectionState);
        if (pc.connectionState === 'connected' && clockTimer === null) {
            startClock();
            const mine = attempt;
            setTimeout(() => { if (mine === attempt) showVideo(); }, VIDEO_WAIT_MS);
        } else if (pc.connectionState === 'failed') {
            hangUp('Connexion vidéo impossible : vérifiez que le téléphone et le PC sont sur le même réseau.').catch(logError);
        }
    }

    /** Starts a video call to an agent. */
    async function start(userId, userName) {
        if (busy) return;   // one call at a time
        busy = true;
        const mine = ++attempt;
        showOverlay(userName);
        setPhase('ringing', 'Préparation de la caméra…');

        let stream;
        try {
            stream = await navigator.mediaDevices.getUserMedia(MEDIA);
        } catch (error) {
            if (mine === attempt) finish(MEDIA_ERRORS[error.name] || 'Impossible d\'accéder à la caméra ou au micro.');
            return;
        }
        if (mine !== attempt) {   // hung up while the browser was asking for the camera
            stream.getTracks().forEach(t => t.stop());
            return;
        }
        localStream = stream;
        ui.local.srcObject = localStream;

        try {
            pc = new RTCPeerConnection({ iceServers: ICE_SERVERS });
            localStream.getTracks().forEach(track => pc.addTrack(track, localStream));
            pc.addEventListener('track', event => { ui.remote.srcObject = event.streams[0]; });
            pc.addEventListener('connectionstatechange', onConnectionState);
            openChannel(pc);   // before the offer, so the offer contains it

            await pc.setLocalDescription(await pc.createOffer());
            await waitForIceGathering(pc);
            if (mine !== attempt) return;   // hung up while preparing (finish() already cleaned up)

            const call = await api('POST', '/api/calls', { userId, offer: pc.localDescription.sdp });
            if (mine !== attempt) {   // hung up while the call was being created: cancel it on the server
                api('PUT', `/api/calls/${call.id}/end`).catch(() => { /* already closed */ });
                return;
            }
            callId = call.id;
            answered = false;
            setPhase('ringing', 'Appel en cours…');
            poll().catch(logError);
        } catch (error) {
            if (mine === attempt) finish(error.message);
        }
    }

    async function poll() {
        if (callId === null) return;
        try {
            const call = await api('GET', `/api/calls/${callId}`);
            if (call.status === 'ACCEPTED' && !answered && pc) {
                answered = true;
                acceptedAt = performance.now();
                logStep("réponse de l'agent reçue");
                setPhase('connecting', 'Connexion en cours…');
                await pc.setRemoteDescription({ type: 'answer', sdp: call.answer });
            } else if (END_MESSAGES[call.status]) {
                finish(END_MESSAGES[call.status]);
                return;
            }
        } catch (error) {
            // network hiccup: try again at the next tick
            console.warn('Appel vidéo :', error.message);
        }
        if (callId !== null) schedulePoll(ui.root.dataset.phase === 'active' ? POLL_MS : RING_POLL_MS);
    }

    function schedulePoll(delay) {
        pollTimer = setTimeout(() => { poll().catch(logError); }, delay);
    }

    /** "Raccrocher" button (or connection failure): tells the server, then closes. */
    async function hangUp(message) {
        const id = callId;
        callId = null;
        if (id !== null) {
            try {
                await api('PUT', `/api/calls/${id}/end`);
            } catch {
                // already ended / missed on the server: nothing to do
            }
        }
        finish(typeof message === 'string' ? message : END_MESSAGES.ENDED);
    }

    /** Frees the camera and the connection, then shows the end message. */
    function finish(message) {
        busy = false;
        attempt++;
        acceptedAt = null;
        callId = null;
        clearTimeout(pollTimer);
        clearInterval(clockTimer);
        clockTimer = null;
        if (pc) {
            pc.close();
            pc = null;
        }
        if (localStream) {
            localStream.getTracks().forEach(t => t.stop());
            localStream = null;
        }
        channel = null;   // closed with the connection
        showRemoteState({ camera: true, mic: true });
        ui.remote.srcObject = null;
        ui.local.srcObject = null;
        setPhase('ended', '');
        ui.controls.classList.add('d-none');
        ui.endText.textContent = message;
        ui.endBox.classList.remove('d-none');
        ui.close.focus();
        closeTimer = setTimeout(hideOverlay, AUTO_CLOSE_MS);
    }

    // Leaving the page during a call = hang up (keepalive: the request survives the page)
    window.addEventListener('pagehide', () => {
        if (callId === null) return;
        fetch(`/api/calls/${callId}/end`, { method: 'PUT', headers: jsonHeaders(), keepalive: true }).catch(logError);
    });

    // ===== Buttons =====

    // Messagerie: the open conversation is in messages.js (activeUserId) and in the chat header
    const chatVideo = document.getElementById('chat-video');
    if (chatVideo) {
        chatVideo.addEventListener('click', () => {
            // activeUserId is declared by messages.js (same page)
            const userId = typeof activeUserId === 'undefined' ? null : activeUserId;
            if (userId !== null) start(userId, document.getElementById('chat-name').textContent).catch(logError);
        });
    }

    // Messagerie: call history messages ("📹 Appel manqué"...) shown as a centered grey line, not a bubble.
    // messages.js redraws #chat-body at each refresh: we only add a class to the admin's 📹 messages.
    const chatBody = document.getElementById('chat-body');
    if (chatBody) {
        const CALL_EMOJI = '📹';
        const NOT_ANSWERED = ['Appel refusé', 'Appel manqué', 'Appel annulé'];
        const markCallEvents = () => {
            chatBody.querySelectorAll('.bubble-row.mine:not(.call-event)').forEach(row => {
                const textBox = row.querySelector('.bubble-text');
                const text = textBox?.textContent || '';
                if (!text.startsWith(CALL_EMOJI) || row.querySelector('audio, img, .chat-file')) return;
                row.classList.add('call-event');
                // The emoji looks like a tape on Windows: show a Bootstrap icon instead (display only)
                const label = text.slice(CALL_EMOJI.length).trim();
                const icon = document.createElement('i');
                icon.className = `bi ${NOT_ANSWERED.includes(label) ? 'bi-telephone-x' : 'bi-camera-video'} call-event-icon`;
                icon.setAttribute('aria-hidden', 'true');
                textBox.textContent = label;
                textBox.prepend(icon);
            });
        };
        new MutationObserver(markCallEvents).observe(chatBody, { childList: true });
        markCallEvents();
    }

    // Map: add "Appel vidéo" under "Demander la position" when a popup opens (map is declared by map.js)
    if (typeof map !== 'undefined' && typeof L !== 'undefined' && map instanceof L.Map) {
        map.on('popupopen', event => {
            const box = event.popup.getElement();
            const request = box.querySelector('.popup-request');
            if (!request || box.querySelector('.popup-video')) return;
            const video = document.createElement('button');
            video.type = 'button';
            video.className = 'btn btn-sm w-100 mt-2 popup-video';
            video.innerHTML = '<i class="bi bi-camera-video me-1"></i>Appel vidéo';
            const name = box.querySelector('strong')?.textContent || 'Agent';
            video.addEventListener('click', () => {
                map.closePopup();
                start(Number(request.dataset.user), name).catch(logError);
            });
            request.after(video);   // no popup.update(): it would rewrite the content and remove this button
        });
    }

    window.SmartGeoCall = { start };
})();
