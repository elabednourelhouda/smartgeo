package ma.smartgeo.service;

import ma.smartgeo.api.dto.CallResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.Call;
import ma.smartgeo.entity.CallStatus;
import ma.smartgeo.entity.Message;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.CallRepository;
import ma.smartgeo.repository.MessageRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * Video calls: the admin calls, the user's phone accepts or refuses.
 * No WebSocket: each side sends its complete WebRTC description (offer / answer) by REST
 * and checks the call status regularly.
 */
@Service
public class CallService {

    /** A call still RINGING after this delay becomes MISSED. */
    public static final Duration RING_TIMEOUT = Duration.ofSeconds(45);
    /** An ACCEPTED call nobody hung up (closed browser...) becomes ENDED after this delay. */
    public static final Duration MAX_CALL_DURATION = Duration.ofHours(1);
    /** An SDP is a few KB: anything bigger is not a real offer / answer. */
    private static final int MAX_SDP_LENGTH = 100_000;
    private static final List<CallStatus> OPEN = List.of(CallStatus.RINGING, CallStatus.ACCEPTED);

    /** Start of every call history message (call.js shows them as an event line, not a bubble). */
    public static final String HISTORY_PREFIX = "📹 ";

    private final CallRepository callRepository;
    private final UserRepository userRepository;
    private final MessageRepository messageRepository;

    public CallService(CallRepository callRepository, UserRepository userRepository,
                       MessageRepository messageRepository) {
        this.callRepository = callRepository;
        this.userRepository = userRepository;
        this.messageRepository = messageRepository;
    }

    /** Web admin: "Appel vidéo". */
    @Transactional
    public CallResponse create(Account current, Long userId, String offer) {
        if (!(current instanceof Admin admin)) {
            throw new AccessDeniedException("Réservé à l'administrateur.");
        }
        if (userId == null) {
            throw new IllegalArgumentException("Choisissez un utilisateur.");
        }
        String validOffer = checkSdp(offer, "L'offre de l'appel");
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalArgumentException("Ce compte est désactivé.");
        }
        closeOldCalls();
        if (callRepository.existsByUserIdAndStatusIn(userId, OPEN)) {
            throw new IllegalArgumentException("Un appel est déjà en cours avec cet utilisateur.");
        }

        Call call = new Call();
        call.setAdmin(admin);
        call.setUser(user);
        call.setOffer(validOffer);
        return CallResponse.from(callRepository.save(call));
    }

    /** Phone: the call ringing for the current user, if any. */
    @Transactional
    public Optional<CallResponse> incoming(Account current) {
        closeOldCalls();
        return callRepository.findTopByUserIdAndStatusOrderByCreatedAtDesc(current.getId(), CallStatus.RINGING)
                .map(CallResponse::from);
    }

    /** Admin or the called user: status, offer and answer. */
    @Transactional
    public CallResponse get(Account current, Long id) {
        closeOldCalls();
        Call call = find(id);
        checkParticipant(current, call);
        return CallResponse.from(call);
    }

    /** Phone: "Accepter" with its WebRTC answer. */
    @Transactional
    public CallResponse answer(Account current, Long id, String answer) {
        closeOldCalls();
        Call call = find(id);
        checkCalledUser(current, call);
        String validAnswer = checkSdp(answer, "La réponse de l'appel");
        checkTransition(call, CallStatus.ACCEPTED);
        call.setAnswer(validAnswer);
        call.setStatus(CallStatus.ACCEPTED);
        call.setAnsweredAt(Instant.now());
        return CallResponse.from(call);
    }

    /** Phone: "Refuser". */
    @Transactional
    public CallResponse refuse(Account current, Long id) {
        closeOldCalls();
        Call call = find(id);
        checkCalledUser(current, call);
        checkTransition(call, CallStatus.REFUSED);
        Instant now = Instant.now();
        call.setAnsweredAt(now);
        close(call, CallStatus.REFUSED, now);
        return CallResponse.from(call);
    }

    /** Either side hangs up (the admin can also cancel while it is ringing). */
    @Transactional
    public CallResponse end(Account current, Long id) {
        closeOldCalls();
        Call call = find(id);
        checkParticipant(current, call);
        checkTransition(call, CallStatus.ENDED);
        close(call, CallStatus.ENDED, Instant.now());
        return CallResponse.from(call);
    }

    /** RINGING for too long → MISSED; ACCEPTED for too long → ENDED. Checked at each call, like position requests. */
    private void closeOldCalls() {
        Instant now = Instant.now();
        callRepository.findByStatusAndCreatedAtBefore(CallStatus.RINGING, now.minus(RING_TIMEOUT))
                .forEach(c -> close(c, CallStatus.MISSED, now));
        callRepository.findByStatusAndCreatedAtBefore(CallStatus.ACCEPTED, now.minus(MAX_CALL_DURATION))
                .forEach(c -> close(c, CallStatus.ENDED, now));
    }

    /** Final status of a call + its line in the conversation history (like WhatsApp). */
    private void close(Call call, CallStatus status, Instant now) {
        // The admin cancelling while it rings is an ENDED call that was never answered
        boolean cancelled = status == CallStatus.ENDED && call.getStatus() == CallStatus.RINGING;
        call.setStatus(status);
        call.setEndedAt(now);

        Message message = new Message();
        message.setSender(call.getAdmin());
        message.setReceiver(call.getUser());
        message.setContent(HISTORY_PREFIX + historyText(call, cancelled));
        // Only a missed call stays unread: the agent gets the usual "new message" notification
        if (status != CallStatus.MISSED) {
            message.setReadAt(now);
        }
        messageRepository.save(message);
    }

    private static String historyText(Call call, boolean cancelled) {
        if (cancelled) {
            return "Appel annulé";
        }
        return switch (call.getStatus()) {
            case REFUSED -> "Appel refusé";
            case MISSED -> "Appel manqué";
            default -> "Appel vidéo · " + formatDuration(Duration.between(call.getAnsweredAt(), call.getEndedAt()));
        };
    }

    /** "45 s", "2 min 15 s", "1 h 5 min". */
    static String formatDuration(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        if (seconds >= 3600) {
            return (seconds / 3600) + " h " + (seconds % 3600 / 60) + " min";
        }
        if (seconds >= 60) {
            return (seconds / 60) + " min " + (seconds % 60) + " s";
        }
        return seconds + " s";
    }

    private Call find(Long id) {
        return callRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Appel introuvable."));
    }

    /** Only the admin or the called user can see or hang up a call. */
    private static void checkParticipant(Account current, Call call) {
        if (!(current instanceof Admin) && !call.getUser().getId().equals(current.getId())) {
            throw new AccessDeniedException("Accès refusé.");
        }
    }

    /** Only the called user can accept or refuse. */
    private static void checkCalledUser(Account current, Call call) {
        if (!call.getUser().getId().equals(current.getId())) {
            throw new AccessDeniedException("Seul l'utilisateur appelé peut répondre.");
        }
    }

    private static void checkTransition(Call call, CallStatus next) {
        CallStatus now = call.getStatus();
        boolean allowed = switch (next) {
            case ACCEPTED, REFUSED -> now == CallStatus.RINGING;
            case ENDED -> OPEN.contains(now);
            default -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException("Changement de statut impossible : " + now + " → " + next + ".");
        }
    }

    private static String checkSdp(String sdp, String label) {
        if (sdp == null || sdp.isBlank()) {
            throw new IllegalArgumentException(label + " est obligatoire.");
        }
        if (sdp.length() > MAX_SDP_LENGTH) {
            throw new IllegalArgumentException(label + " est trop longue.");
        }
        return sdp;
    }
}
