package ma.smartgeo.api;

import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    // Ce que le téléphone envoie : { "username": "...", "password": "..." }
    public record LoginRequest(String username, String password) {}

    // Ce que le serveur répond : { "token": "...", "user": { "id", "name", "role" } }
    public record UserInfo(Long id, String name, String role) {}
    public record LoginResponse(String token, UserInfo user) {}

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthController(AccountRepository accountRepository,
                          PasswordEncoder passwordEncoder,
                          JwtService jwtService) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request) {
        Account account = accountRepository.findByUsername(request.username()).orElse(null);

        // Compte inconnu, désactivé ou mauvais mot de passe → 401 (non autorisé)
        if (account == null
                || account.getStatus() == AccountStatus.DISABLED
                || !passwordEncoder.matches(request.password(), account.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        // Tout est bon → on fabrique le badge
        String token = jwtService.generateToken(account.getUsername(), account.getRole());
        UserInfo user = new UserInfo(account.getId(), account.getName(), account.getRole());
        return ResponseEntity.ok(new LoginResponse(token, user));
    }
}