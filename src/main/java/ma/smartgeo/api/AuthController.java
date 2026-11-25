package ma.smartgeo.api;

import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    // --- Formats JSON échangés avec le téléphone ---
    public record LoginRequest(String username, String password) {}
    public record UserInfo(Long id, String name, String username, String phone, String role) {}
    public record LoginResponse(String token, UserInfo user) {}
    public record PasswordChange(String current, String newPassword) {}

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

    // Transforme un compte de la base en infos à renvoyer (jamais le mot de passe !)
    private UserInfo toUserInfo(Account account) {
        return new UserInfo(account.getId(), account.getName(), account.getUsername(),
                account.getPhone(), account.getRole());
    }

    /** Connexion : renvoie un badge JWT. */
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest request) {
        Account account = accountRepository.findByUsername(request.username()).orElse(null);

        if (account == null
                || account.getStatus() == AccountStatus.DISABLED
                || !passwordEncoder.matches(request.password(), account.getPassword())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String token = jwtService.generateToken(account.getUsername(), account.getRole());
        return ResponseEntity.ok(new LoginResponse(token, toUserInfo(account)));
    }

    /** Qui suis-je ? (le compte du badge présenté) */
    @GetMapping("/me")
    public ResponseEntity<UserInfo> me(Principal principal) {
        return accountRepository.findByUsername(principal.getName())
                .map(account -> ResponseEntity.ok(toUserInfo(account)))
                .orElse(ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    /** Changer son mot de passe. */
    @PutMapping("/password")
    public ResponseEntity<String> changePassword(@RequestBody PasswordChange request,
                                                 Principal principal) {
        Account account = accountRepository.findByUsername(principal.getName()).orElse(null);
        if (account == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (request.current() == null
                || !passwordEncoder.matches(request.current(), account.getPassword())) {
            return ResponseEntity.badRequest().body("Mot de passe actuel incorrect");
        }
        if (request.newPassword() == null || request.newPassword().length() < 4) {
            return ResponseEntity.badRequest().body("Le nouveau mot de passe doit faire au moins 4 caractères");
        }

        account.setPassword(passwordEncoder.encode(request.newPassword()));
        accountRepository.save(account);
        return ResponseEntity.noContent().build();
    }

    /** Déconnexion de l'appli. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        // Avec un JWT, le serveur ne garde rien en mémoire :
        // c'est le téléphone qui supprime son badge. On confirme juste.
        return ResponseEntity.noContent().build();
    }
}