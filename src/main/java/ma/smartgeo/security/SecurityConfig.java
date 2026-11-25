package ma.smartgeo.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Outil qui chiffre les mots de passe (BCrypt)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Les règles de sécurité du site web
    @Bean
    public SecurityFilterChain webSecurity(HttpSecurity http) {
        http
                // 1. Qui a le droit d'aller où
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/error", "/favicon.ico",
                                "/css/**", "/js/**", "/mock/**",
                                "/img/**", "/images/**", "/fonts/**").permitAll()
                        .requestMatchers("/h2-console/**").permitAll()
                        .anyRequest().hasRole("ADMIN")
                )
                // 2. Utiliser la page de connexion de Nora
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/dashboard", true)
                        .permitAll()
                )
                // 3. Déconnexion
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                )
                // 4. Laisser la console H2 fonctionner (développement uniquement)
                .csrf(csrf -> csrf.ignoringRequestMatchers("/h2-console/**"))
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }
}