package ma.smartgeo.api;

import ma.smartgeo.api.dto.ScheduleRequest;
import ma.smartgeo.api.dto.ScheduleResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.ScheduleService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

/** Tracking schedules: web admin (session) and Android app (JWT). */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final AccountRepository accountRepository;

    public ScheduleController(ScheduleService scheduleService, AccountRepository accountRepository) {
        this.scheduleService = scheduleService;
        this.accountRepository = accountRepository;
    }

    /** Admin: all schedules. User: only their own. */
    @GetMapping
    public List<ScheduleResponse> list(Principal principal) {
        return scheduleService.listFor(current(principal)).stream()
                .map(ScheduleResponse::from)
                .toList();
    }

    @PostMapping
    public ResponseEntity<ScheduleResponse> create(@RequestBody ScheduleRequest request, Principal principal) {
        ScheduleResponse created = ScheduleResponse.from(scheduleService.create(request, current(principal)));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    public ScheduleResponse update(@PathVariable Long id, @RequestBody ScheduleRequest request, Principal principal) {
        return ScheduleResponse.from(scheduleService.update(id, request, current(principal)));
    }

    private Account current(Principal principal) {
        return accountRepository.findByUsername(principal.getName()).orElseThrow();
    }
}