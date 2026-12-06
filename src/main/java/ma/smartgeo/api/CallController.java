package ma.smartgeo.api;

import ma.smartgeo.api.dto.CallBodies;
import ma.smartgeo.api.dto.CallResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.CallService;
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

/** Video calls: web admin (session) calls, Android app (JWT) answers. */
@RestController
@RequestMapping("/api/calls")
public class CallController {

    private final CallService callService;
    private final AccountRepository accountRepository;

    public CallController(CallService callService, AccountRepository accountRepository) {
        this.callService = callService;
        this.accountRepository = accountRepository;
    }

    @PostMapping
    public ResponseEntity<CallResponse> create(@RequestBody CallBodies.Create body, Principal principal) {
        CallResponse created = callService.create(current(principal), body.userId(), body.offer());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** 200 with the ringing call, or 204 when nobody is calling. */
    @GetMapping("/incoming")
    public ResponseEntity<CallResponse> incoming(Principal principal) {
        return callService.incoming(current(principal))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public CallResponse get(@PathVariable("id") Long id, Principal principal) {
        return callService.get(current(principal), id);
    }

    @PutMapping("/{id}/answer")
    public CallResponse answer(@PathVariable("id") Long id, @RequestBody CallBodies.Answer body,
                               Principal principal) {
        return callService.answer(current(principal), id, body.answer());
    }

    @PutMapping("/{id}/refuse")
    public CallResponse refuse(@PathVariable("id") Long id, Principal principal) {
        return callService.refuse(current(principal), id);
    }

    @PutMapping("/{id}/end")
    public CallResponse end(@PathVariable("id") Long id, Principal principal) {
        return callService.end(current(principal), id);
    }

    private Account current(Principal principal) {
        return accountRepository.findByUsername(principal.getName()).orElseThrow();
    }
}
