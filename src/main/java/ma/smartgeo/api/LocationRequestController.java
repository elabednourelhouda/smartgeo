package ma.smartgeo.api;

import ma.smartgeo.api.dto.LocationRequestBodies;
import ma.smartgeo.api.dto.LocationRequestResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.LocationRequestService;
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

/** Position requests: web admin (session) and Android app (JWT). */
@RestController
@RequestMapping("/api/location-requests")
public class LocationRequestController {

    private final LocationRequestService requestService;
    private final AccountRepository accountRepository;

    public LocationRequestController(LocationRequestService requestService, AccountRepository accountRepository) {
        this.requestService = requestService;
        this.accountRepository = accountRepository;
    }

    @GetMapping
    public List<LocationRequestResponse> list(Principal principal) {
        return requestService.list(current(principal));
    }

    @PostMapping
    public ResponseEntity<LocationRequestResponse> create(@RequestBody LocationRequestBodies.Create body,
                                                          Principal principal) {
        LocationRequestResponse created = requestService.create(current(principal), body.userId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}/status")
    public LocationRequestResponse updateStatus(@PathVariable("id") Long id,
                                                @RequestBody LocationRequestBodies.StatusUpdate body,
                                                Principal principal) {
        return requestService.updateStatus(current(principal), id, body);
    }

    private Account current(Principal principal) {
        return accountRepository.findByUsername(principal.getName()).orElseThrow();
    }
}