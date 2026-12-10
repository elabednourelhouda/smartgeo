package ma.smartgeo.security;

import ma.smartgeo.entity.Admin;
import ma.smartgeo.repository.AccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Au démarrage du serveur : crée le compte admin s'il n'existe pas encore.
 * Mot de passe : propriété smartgeo.admin.password (variable d'environnement ADMIN_PASSWORD en production).
 */
@Component
public class AdminInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;

    public AdminInitializer(AccountRepository accountRepository, PasswordEncoder passwordEncoder,
                            @Value("${smartgeo.admin.password}") String adminPassword) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(String... args) {
        if (accountRepository.findByUsername("admin").isPresent()) {
            return;
        }

        Admin admin = new Admin();
        admin.setName("Administrateur");
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode(adminPassword));
        accountRepository.save(admin);

        log.info("Compte admin créé (identifiant : admin)");
    }
}