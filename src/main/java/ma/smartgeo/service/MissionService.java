package ma.smartgeo.service;

import ma.smartgeo.api.dto.MissionRequest;
import ma.smartgeo.api.dto.MissionResponse;
import ma.smartgeo.api.dto.MissionStatusUpdate;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Mission;
import ma.smartgeo.entity.MissionStatus;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.MissionRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

@Service
public class MissionService {

    /** A mission is "late" 15 min after its planned time if the agent is not on site yet. */
    public static final Duration LATE_AFTER = Duration.ofMinutes(15);

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final MissionRepository missions;
    private final UserRepository users;

    public MissionService(MissionRepository missions, UserRepository users) {
        this.missions = missions;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<MissionResponse> forDay(LocalDate date, Long userId) {
        List<Mission> list = (userId == null)
                ? missions.findByScheduledDateOrderByPlannedTimeAsc(date)
                : missions.findByUserIdAndScheduledDateOrderByPlannedTimeAsc(userId, date);
        return list.stream().map(this::toResponse).toList();
    }

    @Transactional
    public MissionResponse create(MissionRequest body) {
        Mission mission = new Mission();
        apply(mission, body);
        return toResponse(missions.save(mission));
    }

    @Transactional
    public MissionResponse update(Long id, MissionRequest body) {
        Mission mission = find(id);
        if (mission.getStatus() == MissionStatus.DONE) {
            throw new IllegalArgumentException("Une mission terminée ne peut plus être modifiée.");
        }
        apply(mission, body);
        return toResponse(mission);
    }

    @Transactional
    public void delete(Long id) {
        missions.delete(find(id));
    }

    /**
     * Status change. agentId = id of the agent calling from the app, or null for the admin.
     */
    @Transactional
    public MissionResponse updateStatus(Long id, MissionStatusUpdate body, Long agentId) {
        Mission mission = find(id);
        boolean admin = (agentId == null);
        if (!admin && !mission.getUser().getId().equals(agentId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette mission ne vous est pas attribuée.");
        }

        MissionStatus target = parseStatus(body.status());
        MissionStatus current = mission.getStatus();
        if (!isAllowed(current, target, admin)) {
            throw new IllegalArgumentException("Changement de statut impossible : " + current + " → " + target + ".");
        }

        boolean auto = Boolean.TRUE.equals(body.auto());
        if (target == MissionStatus.ON_SITE && auto) {
            // Automatic check-in: the phone must really be inside the zone (with a small margin).
            if (body.latitude() == null || body.longitude() == null) {
                throw new IllegalArgumentException("Position manquante pour le pointage automatique.");
            }
            double distance = distanceMeters(body.latitude(), body.longitude(),
                    mission.getLatitude(), mission.getLongitude());
            if (distance > mission.getRadiusMeters() * 1.5) {
                throw new IllegalArgumentException("Vous n'êtes pas encore sur place.");
            }
        }

        Instant now = Instant.now();
        switch (target) {
            case ON_THE_WAY -> mission.setStartedAt(now);
            case ON_SITE -> {
                if (mission.getStartedAt() == null) {
                    mission.setStartedAt(now);
                }
                mission.setArrivedAt(now);
                mission.setAutoCheckIn(auto);
            }
            case DONE -> {
                String report = body.report() == null ? "" : body.report().trim();
                if (report.length() > 1000) {
                    throw new IllegalArgumentException("Le compte rendu ne doit pas dépasser 1000 caractères.");
                }
                if (!report.isEmpty()) {
                    mission.setReport(report);
                }
                mission.setCompletedAt(now);
                mission.setProofLatitude(body.latitude());
                mission.setProofLongitude(body.longitude());
            }
            default -> {
                // TODO / CANCELLED: nothing else to record
            }
        }
        mission.setStatus(target);
        return toResponse(mission);
    }

    /**
     * Photo proof taken by the agent on site (or right after finishing).
     * The file is only saved once the checks pass.
     */
    @Transactional
    public MissionResponse attachProof(Long id, Long agentId, Supplier<String> storeFile) {
        Mission mission = find(id);
        if (!mission.getUser().getId().equals(agentId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cette mission ne vous est pas attribuée.");
        }
        if (mission.getStatus() != MissionStatus.ON_SITE && mission.getStatus() != MissionStatus.DONE) {
            throw new IllegalArgumentException("La photo se prend une fois sur place.");
        }
        mission.setProofUrl(storeFile.get());
        return toResponse(mission);
    }

    private static boolean isAllowed(MissionStatus from, MissionStatus to, boolean admin) {
        if (admin && to == MissionStatus.CANCELLED) {
            return from != MissionStatus.DONE && from != MissionStatus.CANCELLED;
        }
        if (admin && from == MissionStatus.CANCELLED && to == MissionStatus.TODO) {
            return true;
        }
        return switch (from) {
            case TODO -> to == MissionStatus.ON_THE_WAY || to == MissionStatus.ON_SITE;
            case ON_THE_WAY -> to == MissionStatus.ON_SITE;
            case ON_SITE -> to == MissionStatus.DONE;
            default -> false;
        };
    }

    public boolean isLate(Mission mission) {
        MissionStatus status = mission.getStatus();
        if (status != MissionStatus.TODO && status != MissionStatus.ON_THE_WAY) {
            return false;
        }
        if (mission.getPlannedTime() == null) {
            return mission.getScheduledDate().isBefore(LocalDate.now());
        }
        LocalDateTime planned = LocalDateTime.of(mission.getScheduledDate(), mission.getPlannedTime());
        return LocalDateTime.now().isAfter(planned.plus(LATE_AFTER));
    }

    public MissionResponse toResponse(Mission mission) {
        return MissionResponse.from(mission, isLate(mission));
    }

    private Mission find(Long id) {
        return missions.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Mission introuvable."));
    }

    private void apply(Mission mission, MissionRequest body) {
        if (body.userId() == null) {
            throw new IllegalArgumentException("Choisissez un agent.");
        }
        User user = users.findById(body.userId())
                .orElseThrow(() -> new NoSuchElementException("Agent introuvable."));
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalArgumentException("Ce compte est désactivé.");
        }

        String title = body.title() == null ? "" : body.title().trim();
        if (title.isEmpty()) {
            throw new IllegalArgumentException("Le titre est obligatoire.");
        }
        if (title.length() > 120) {
            throw new IllegalArgumentException("Le titre ne doit pas dépasser 120 caractères.");
        }
        if (body.description() != null && body.description().length() > 1000) {
            throw new IllegalArgumentException("La description ne doit pas dépasser 1000 caractères.");
        }

        Double lat = body.latitude();
        Double lng = body.longitude();
        if (lat == null || lng == null || lat < -90 || lat > 90 || lng < -180 || lng > 180) {
            throw new IllegalArgumentException("Placez la mission sur la carte.");
        }

        int radius = body.radiusMeters() == null ? 100 : body.radiusMeters();
        if (radius < 30 || radius > 1000) {
            throw new IllegalArgumentException("Le rayon doit être compris entre 30 et 1000 m.");
        }

        if (body.scheduledDate() == null || body.scheduledDate().isBlank()) {
            throw new IllegalArgumentException("La date est obligatoire.");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(body.scheduledDate().trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date invalide (format AAAA-MM-JJ).");
        }

        LocalTime time = null;
        if (body.plannedTime() != null && !body.plannedTime().isBlank()) {
            try {
                time = LocalTime.parse(body.plannedTime().trim(), HH_MM);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Heure invalide (format HH:mm).");
            }
        }

        mission.setUser(user);
        mission.setTitle(title);
        mission.setDescription(body.description() == null ? null : body.description().trim());
        mission.setAddress(body.address() == null ? null : body.address().trim());
        mission.setLatitude(lat);
        mission.setLongitude(lng);
        mission.setRadiusMeters(radius);
        mission.setScheduledDate(date);
        mission.setPlannedTime(time);
    }

    private static MissionStatus parseStatus(String value) {
        try {
            return MissionStatus.valueOf(value == null ? "" : value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut inconnu : " + value + ".");
        }
    }

    /** Distance in meters between two GPS points (haversine formula). */
    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }
}