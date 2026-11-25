package ma.smartgeo.security;

import ma.smartgeo.entity.Admin;
import ma.smartgeo.repository.AccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Au démarrage du serveur : crée le compte admin s'il n'existe pas encore.
 */
@Component
public class AdminInitializer implements CommandLineRunner {

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminInitializer(AccountRepository accountRepository, PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        // Si le compte "admin" existe déjà, on ne fait rien
        if (accountRepository.findByUsername("admin").isPresent()) {
            return;
        }

        Admin admin = new Admin();
        admin.setName("Administrateur");
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode("admin1234")); // chiffré en BCrypt
        accountRepository.save(admin);

        System.out.println(">>> Compte admin créé (identifiant : admin / mot de passe : admin1234)");
    }
}