package ma.smartgeo.service;

import ma.smartgeo.api.dto.LocationRequestBodies;
import ma.smartgeo.api.dto.LocationRequestResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.LocationRequest;
import ma.smartgeo.entity.Position;
import ma.smartgeo.entity.RequestStatus;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.LocationRequestRepository;
import ma.smartgeo.repository.PositionRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

/**
 * Position requests: the admin asks, the user's phone answers.
 * A request never bypasses the user's choice (paused sharing = REFUSED).
 */
@Service
public class LocationRequestService {

    /** A request with no final answer after this delay becomes EXPIRED. */
    public static final Duration EXPIRES_AFTER = Duration.ofMinutes(2);
    private static final List<RequestStatus> OPEN = List.of(RequestStatus.PENDING, RequestStatus.DELIVERED);

    private final LocationRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final PositionRepository positionRepository;

    public LocationRequestService(LocationRequestRepository requestRepository,
                                  UserRepository userRepository,
                                  PositionRepository positionRepository) {
        this.requestRepository = requestRepository;
        this.userRepository = userRepository;
        this.positionRepository = positionRepository;
    }

    /** Admin: all requests. User (app): only the ones sent to them. Newest first. */
    @Transactional
    public List<LocationRequestResponse> list(Account current) {
        expireOldRequests();
        List<LocationRequest> requests = current instanceof Admin
                ? requestRepository.findAllByOrderByRequestedAtDesc()
                : requestRepository.findByUserIdOrderByRequestedAtDesc(current.getId());
        return requests.stream().map(LocationRequestResponse::from).toList();
    }

    /** Web admin: "Demander la position". */
    @Transactional
    public LocationRequestResponse create(Account current, Long userId) {
        if (!(current instanceof Admin admin)) {
            throw new AccessDeniedException("Réservé à l'administrateur.");
        }
        if (userId == null) {
            throw new IllegalArgumentException("Choisissez un utilisateur.");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalArgumentException("Ce compte est désactivé.");
        }
        expireOldRequests();
        boolean alreadyOpen = requestRepository.findByUserIdOrderByRequestedAtDesc(userId).stream()
                .anyMatch(r -> OPEN.contains(r.getStatus()));
        if (alreadyOpen) {
            throw new IllegalArgumentException("Une demande est déjà en cours pour cet utilisateur.");
        }

        LocationRequest request = new LocationRequest();
        request.setAdmin(admin);
        request.setUser(user);
        return LocationRequestResponse.from(requestRepository.save(request));
    }

    /** Phone (or admin): DELIVERED, then TRANSMITTED or REFUSED. */
    @Transactional
    public LocationRequestResponse updateStatus(Account current, Long id, LocationRequestBodies.StatusUpdate body) {
        LocationRequest request = requestRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Demande introuvable."));
        Long targetUserId = request.getUser().getId();
        if (!(current instanceof Admin) && !targetUserId.equals(current.getId())) {
            throw new AccessDeniedException("Accès refusé.");
        }

        RequestStatus next = parseStatus(body == null ? null : body.status());
        RequestStatus now = request.getStatus();
        boolean allowed = switch (next) {
            case DELIVERED -> now == RequestStatus.PENDING;
            case TRANSMITTED, REFUSED -> OPEN.contains(now);
            default -> false;
        };
        if (!allowed) {
            throw new IllegalArgumentException("Changement de statut impossible : " + now + " → " + next + ".");
        }

        if (next == RequestStatus.TRANSMITTED) {
            Long positionId = body.positionId();
            Position position = positionId != null
                    ? positionRepository.findById(positionId)
                    .filter(p -> p.getUser().getId().equals(targetUserId))
                    .orElseThrow(() -> new IllegalArgumentException("Position invalide."))
                    : positionRepository.findTopByUserIdOrderByRecordedAtDesc(targetUserId)
                    .orElseThrow(() -> new IllegalArgumentException("Aucune position à transmettre."));
            request.setPosition(position);
        }
        request.setStatus(next);
        if (next != RequestStatus.DELIVERED) {
            request.setRespondedAt(Instant.now());
        }
        return LocationRequestResponse.from(request);
    }

    private void expireOldRequests() {
        Instant limit = Instant.now().minus(EXPIRES_AFTER);
        requestRepository.findByStatusInAndRequestedAtBefore(OPEN, limit)
                .forEach(r -> r.setStatus(RequestStatus.EXPIRED));
    }

    private static RequestStatus parseStatus(String status) {
        if (status == null) {
            throw new IllegalArgumentException("Le statut est obligatoire.");
        }
        try {
            return RequestStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut inconnu : " + status + ".");
        }
    }
}