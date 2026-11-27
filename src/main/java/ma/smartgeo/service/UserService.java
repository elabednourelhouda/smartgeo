package ma.smartgeo.service;

import ma.smartgeo.api.dto.UserRequest;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.regex.Pattern;

/** Create / edit users from the web admin. Same checks as the form in users.js. */
@Service
public class UserService {

    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,}$");
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository,
                       AccountRepository accountRepository,
                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User create(UserRequest request) {
        String password = request.password() == null ? "" : request.password();
        checkPassword(password);
        User user = new User();
        apply(user, request);
        user.setPassword(passwordEncoder.encode(password));
        return userRepository.save(user);
    }

    @Transactional
    public User update(Long id, UserRequest request) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Utilisateur introuvable."));
        apply(user, request);
        String password = request.password();
        if (password != null && !password.isEmpty()) {
            checkPassword(password);
            user.setPassword(passwordEncoder.encode(password));
        }
        return user;
    }

    private void apply(User user, UserRequest request) {
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Le nom complet est obligatoire.");
        }
        String username = request.username() == null ? "" : request.username().trim().toLowerCase(Locale.ROOT);
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException(
                    "L'identifiant doit contenir au moins 3 caractères (lettres minuscules, chiffres, point, tiret).");
        }
        boolean taken = accountRepository.findByUsername(username)
                .map(other -> !other.getId().equals(user.getId()))
                .orElse(false);
        if (taken) {
            throw new IllegalArgumentException("Cet identifiant est déjà utilisé.");
        }
        user.setName(name);
        user.setUsername(username);
        String phone = request.phone();
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setStatus("DISABLED".equals(request.status()) ? AccountStatus.DISABLED : AccountStatus.ACTIVE);
    }

    private void checkPassword(String password) {
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Le mot de passe doit contenir au moins 8 caractères.");
        }
    }
}