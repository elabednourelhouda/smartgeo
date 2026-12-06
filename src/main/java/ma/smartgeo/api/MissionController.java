package ma.smartgeo.api;

import ma.smartgeo.api.dto.MissionRequest;
import ma.smartgeo.api.dto.MissionResponse;
import ma.smartgeo.api.dto.MissionStatusUpdate;
import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.MissionService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Missions.
 * Admin: sees / creates / edits / deletes all missions.
 * Agent (app, JWT): sees only his own missions and changes their status.
 */
@RestController
@RequestMapping("/api/missions")
public class MissionController {

    private final MissionService service;
    private final AccountRepository accounts;

    public MissionController(MissionService service, AccountRepository accounts) {
        this.service = service;
        this.accounts = accounts;
    }

    @GetMapping
    public List<MissionResponse> list(@RequestParam(name = "date", required = false) String date,
                                      @RequestParam(name = "userId", required = false) Long userId,
                                      Authentication auth) {
        Account me = current(auth);
        LocalDate day = parseDate(date);
        if (me instanceof Admin) {
            return service.forDay(day, userId);
        }
        return service.forDay(day, me.getId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MissionResponse create(@RequestBody MissionRequest body, Authentication auth) {
        requireAdmin(auth);
        return service.create(body);
    }

    @PutMapping("/{id}")
    public MissionResponse update(@PathVariable("id") Long id, @RequestBody MissionRequest body,
                                  Authentication auth) {
        requireAdmin(auth);
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id, Authentication auth) {
        requireAdmin(auth);
        service.delete(id);
    }

    @PutMapping("/{id}/status")
    public MissionResponse status(@PathVariable("id") Long id, @RequestBody MissionStatusUpdate body,
                                  Authentication auth) {
        Account me = current(auth);
        return service.updateStatus(id, body, (me instanceof Admin) ? null : me.getId());
    }

    private Account current(Authentication auth) {
        return accounts.findByUsername(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private void requireAdmin(Authentication auth) {
        if (!(current(auth) instanceof Admin)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Réservé à l'administrateur.");
        }
    }

    private static LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) {
            return LocalDate.now();
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Date invalide (format AAAA-MM-JJ).");
        }
    }
}