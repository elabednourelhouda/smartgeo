package ma.smartgeo.api;

import ma.smartgeo.api.dto.PositionRequest;
import ma.smartgeo.api.dto.PositionResponse;
import ma.smartgeo.api.dto.SharingResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.PositionService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

/** GPS positions: the phone (JWT) sends them, the web admin (session) reads them. */
@RestController
@RequestMapping("/api/positions")
public class PositionController {

    private final PositionService positionService;
    private final AccountRepository accountRepository;

    public PositionController(PositionService positionService, AccountRepository accountRepository) {
        this.positionService = positionService;
        this.accountRepository = accountRepository;
    }

    /** Phone: one GPS point. 201 = new, 200 = already received (offline re-send). */
    @PostMapping
    public ResponseEntity<PositionResponse> record(@RequestBody PositionRequest request, Principal principal) {
        PositionService.Saved saved = positionService.record(current(principal), request);
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK).body(saved.position());
    }

    /** Map + dashboard: latest position of each user (with SHARING / PAUSED / STALE). */
    @GetMapping("/latest")
    public List<PositionResponse> latest(Principal principal) {
        return positionService.latest(current(principal));
    }

    /** Trips: ?userId=2&from=2026-11-28T08:00:00Z&to=2026-11-28T18:00:00Z (from/to optional). */
    @GetMapping("/history")
    public List<PositionResponse> history(
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            Principal principal) {
        return positionService.history(current(principal), userId, from, to);
    }

    /** App: sharing state + last position. */
    @GetMapping("/sharing")
    public SharingResponse sharing(Principal principal) {
        return positionService.sharing(current(principal));
    }

    /** App: "Suspendre / Reprendre le partage" → { "enabled": false } */
    @PutMapping("/sharing")
    public SharingResponse setSharing(@RequestBody SharingResponse.Update body, Principal principal) {
        return positionService.setSharing(current(principal), body.enabled());
    }

    private Account current(Principal principal) {
        return accountRepository.findByUsername(principal.getName()).orElseThrow();
    }
}