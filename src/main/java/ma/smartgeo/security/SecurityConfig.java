package ma.smartgeo.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain webSecurity(HttpSecurity http,
                                           JwtService jwtService,
                                           AccountDetailsService accountDetailsService) {

        // Une requête qui présente un badge JWT (appli Android)
        RequestMatcher bearerRequest = request -> {
            String header = request.getHeader("Authorization");
            return header != null && header.startsWith("Bearer ");
        };

        http
                // 1. Qui a le droit d'aller où
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/error", "/favicon.ico",
                                "/css/**", "/js/**", "/mock/**",
                                "/img/**", "/images/**", "/fonts/**").permitAll()
                        .requestMatchers("/h2-console/**").permitAll()
                        .requestMatchers("/api/auth/login").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")   // routes admin : admins seulement
                        .requestMatchers("/api/**").authenticated()          // reste de l'API : tout compte connecté
                        .anyRequest().hasRole("ADMIN")                       // pages web : admins seulement
                )
                // 2. Le vigile JWT passe avant le formulaire de connexion
                .addFilterBefore(new JwtAuthFilter(jwtService, accountDetailsService),
                        UsernamePasswordAuthenticationFilter.class)
                // 3. Sur /api, si on n'est pas connecté : réponse 401 (pas de redirection vers la page de login)
                .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")))
                // 4. Page de connexion de Nora (site web)
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/dashboard", true)
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .permitAll()
                )
                // 5. CSRF : inutile pour la console H2 (dev), le login de l'appli et les requêtes avec badge JWT
                //    (le CSRF protège les cookies du navigateur, le téléphone n'en utilise pas)
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/h2-console/**", "/api/auth/login")
                        .ignoringRequestMatchers(bearerRequest))
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        return http.build();
    }
}