package ma.smartgeo.service;

import ma.smartgeo.api.dto.ScheduleRequest;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.Schedule;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.ScheduleRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Tracking schedules. The admin sees and edits everyone's;
 * a user (Android app) only sees and edits their own.
 */
@Service
public class ScheduleService {

    private static final Set<String> VALID_DAYS = Set.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
    private static final int MIN_FREQUENCY = 5;      // seconds
    private static final int MAX_FREQUENCY = 3600;   // 1 hour

    private final ScheduleRepository scheduleRepository;
    private final UserRepository userRepository;

    public ScheduleService(ScheduleRepository scheduleRepository, UserRepository userRepository) {
        this.scheduleRepository = scheduleRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<Schedule> listFor(Account current) {
        if (current instanceof Admin) {
            return scheduleRepository.findAll();
        }
        return scheduleRepository.findByUserId(current.getId());
    }

    @Transactional
    public Schedule create(ScheduleRequest request, Account current) {
        if (request.userId() == null) {
            throw new IllegalArgumentException("L'utilisateur est obligatoire.");
        }
        checkAllowed(request.userId(), current);
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
        Schedule schedule = new Schedule();
        schedule.setUser(user);
        apply(schedule, request);
        return scheduleRepository.save(schedule);
    }

    @Transactional
    public Schedule update(Long id, ScheduleRequest request, Account current) {
        Schedule schedule = scheduleRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Programmation introuvable."));
        checkAllowed(schedule.getUser().getId(), current);
        apply(schedule, request);
        return schedule;
    }

    /** An admin can touch any schedule; a user only their own. */
    private void checkAllowed(Long userId, Account current) {
        if (!(current instanceof Admin) && !current.getId().equals(userId)) {
            throw new AccessDeniedException("Accès refusé.");
        }
    }

    private void apply(Schedule schedule, ScheduleRequest request) {
        if (request.startTime() == null || request.endTime() == null) {
            throw new IllegalArgumentException("Les heures de début et de fin sont obligatoires.");
        }
        LocalTime start;
        LocalTime end;
        try {
            start = LocalTime.parse(request.startTime());
            end = LocalTime.parse(request.endTime());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Heure invalide (format attendu : HH:mm).");
        }

        boolean enabled = request.enabled() == null || request.enabled();
        List<String> days = request.days() == null ? List.of()
                : Arrays.stream(request.days().split(",")).map(String::trim).filter(d -> !d.isEmpty()).toList();
        if (!VALID_DAYS.containsAll(days)) {
            throw new IllegalArgumentException("Jour invalide.");
        }
        if (enabled && !start.isBefore(end)) {
            throw new IllegalArgumentException("L'heure de fin doit être après l'heure de début.");
        }
        if (enabled && days.isEmpty()) {
            throw new IllegalArgumentException("Choisissez au moins un jour.");
        }
        int frequency = request.frequency() == null ? 30 : request.frequency();
        if (frequency < MIN_FREQUENCY || frequency > MAX_FREQUENCY) {
            throw new IllegalArgumentException("La fréquence doit être comprise entre 5 secondes et 1 heure.");
        }

        schedule.setStartTime(start);
        schedule.setEndTime(end);
        schedule.setDays(String.join(",", days));
        schedule.setFrequency(frequency);
        schedule.setEnabled(enabled);
    }
}