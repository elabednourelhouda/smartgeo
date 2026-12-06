package ma.smartgeo.service;

import ma.smartgeo.api.dto.PositionRequest;
import ma.smartgeo.api.dto.PositionResponse;
import ma.smartgeo.api.dto.SharingResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.Position;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.PositionRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * GPS positions: the phone sends them, the web map reads them.
 * Sharing status: PAUSED (user paused it), STALE (no recent position), SHARING.
 */
@Service
public class PositionService {

    /** The phone's clock may be a bit ahead: refuse points more than 5 min in the future. */
    private static final Duration MAX_CLOCK_DRIFT = Duration.ofMinutes(5);
    private static final Duration DEFAULT_HISTORY = Duration.ofHours(24);

    private final PositionRepository positionRepository;
    private final UserRepository userRepository;

    public PositionService(PositionRepository positionRepository, UserRepository userRepository) {
        this.positionRepository = positionRepository;
        this.userRepository = userRepository;
    }

    /** Result of POST: created = false when the point had already been received (offline re-send). */
    public record Saved(PositionResponse position, boolean created) {
    }

    /** Same rule everywhere (map, dashboard, app). */
    public static String sharingStatus(User user, Position last, Instant now) {
        if (!user.isSharingEnabled()) {
            return "PAUSED";
        }
        if (last == null || last.getRecordedAt().isBefore(now.minus(DashboardService.STALE_AFTER))) {
            return "STALE";
        }
        return "SHARING";
    }

    /** Phone → POST /api/positions */
    @Transactional
    public Saved record(Account current, PositionRequest request) {
        User user = requireUser(current);
        if (!user.isSharingEnabled()) {
            throw new IllegalArgumentException("Le partage de position est en pause.");
        }
        validate(request);

        Optional<Position> existing = positionRepository.findByUserIdAndRecordedAt(user.getId(), request.recordedAt());
        if (existing.isPresent()) {
            return new Saved(toResponse(existing.get()), false);
        }

        Position position = new Position();
        position.setUser(user);
        position.setLatitude(request.latitude());
        position.setLongitude(request.longitude());
        position.setAccuracy(request.accuracy());
        position.setSpeed(request.speed());
        position.setBearing(request.bearing());
        position.setRecordedAt(request.recordedAt());
        position.setBattery(request.battery());
        return new Saved(toResponse(positionRepository.save(position)), true);
    }

    /** Admin: latest position of every active user. User (app): their own (0 or 1 element). */
    @Transactional(readOnly = true)
    public List<PositionResponse> latest(Account current) {
        List<User> users = current instanceof Admin
                ? userRepository.findAllByOrderByNameAsc()
                : List.of(requireUser(current));
        Instant now = Instant.now();
        List<PositionResponse> result = new ArrayList<>();
        for (User user : users) {
            if (user.getStatus() != AccountStatus.ACTIVE) {
                continue;
            }
            positionRepository.findTopByUserIdOrderByRecordedAtDesc(user.getId())
                    .ifPresent(p -> result.add(PositionResponse.from(p, sharingStatus(user, p, now))));
        }
        return result;
    }

    /** Trips page: positions of one user between two dates (default: last 24 h), oldest first. */
    @Transactional(readOnly = true)
    public List<PositionResponse> history(Account current, Long userId, Instant from, Instant to) {
        Long targetId;
        if (current instanceof Admin) {
            if (userId == null) {
                throw new IllegalArgumentException("Le paramètre userId est obligatoire.");
            }
            targetId = userId;
        } else {
            targetId = current.getId();   // a user only sees their own trips
        }
        User user = userRepository.findById(targetId)
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
        Instant end = to == null ? Instant.now() : to;
        Instant start = from == null ? end.minus(DEFAULT_HISTORY) : from;
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("La date de début doit être avant la date de fin.");
        }
        Position last = positionRepository.findTopByUserIdOrderByRecordedAtDesc(targetId).orElse(null);
        String status = sharingStatus(user, last, Instant.now());
        return positionRepository.findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(targetId, start, end).stream()
                .map(p -> PositionResponse.from(p, status))
                .toList();
    }

    /** App "Position" screen: is sharing on, and the last position. */
    @Transactional(readOnly = true)
    public SharingResponse sharing(Account current) {
        User user = requireUser(current);
        Position last = positionRepository.findTopByUserIdOrderByRecordedAtDesc(user.getId()).orElse(null);
        String status = sharingStatus(user, last, Instant.now());
        return new SharingResponse(user.isSharingEnabled(), status,
                last == null ? null : PositionResponse.from(last, status));
    }

    /** App "Suspendre / Reprendre le partage". */
    @Transactional
    public SharingResponse setSharing(Account current, Boolean enabled) {
        if (enabled == null) {
            throw new IllegalArgumentException("Le champ enabled est obligatoire.");
        }
        User user = requireUser(current);
        user.setSharingEnabled(enabled);
        return sharing(user);
    }

    // ===== Helpers =====

    private PositionResponse toResponse(Position p) {
        User user = p.getUser();
        return PositionResponse.from(p, sharingStatus(user, p, Instant.now()));
    }

    /** Only field users (the phone) have positions. Reloads the User so its fields are up to date. */
    private User requireUser(Account current) {
        if (!(current instanceof User)) {
            throw new AccessDeniedException("Réservé aux utilisateurs de l'application.");
        }
        return userRepository.findById(current.getId())
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
    }

    private static void validate(PositionRequest r) {
        if (r.battery() != null && (r.battery() < 0 || r.battery() > 100)) {
            throw new IllegalArgumentException("Niveau de batterie invalide (0 à 100 %).");
        }
        if (r == null || r.latitude() == null || r.longitude() == null || r.recordedAt() == null) {
            throw new IllegalArgumentException("latitude, longitude et recordedAt sont obligatoires.");
        }
        if (r.latitude() < -90 || r.latitude() > 90 || r.longitude() < -180 || r.longitude() > 180) {
            throw new IllegalArgumentException("Coordonnées GPS invalides.");
        }
        if (r.recordedAt().isAfter(Instant.now().plus(MAX_CLOCK_DRIFT))) {
            throw new IllegalArgumentException("La date de la position est dans le futur.");
        }
    }
}