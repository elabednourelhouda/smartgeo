package ma.smartgeo.security;

import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.repository.AccountRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class AccountDetailsService implements UserDetailsService {

    private final AccountRepository accountRepository;

    public AccountDetailsService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // 1. On cherche le compte dans la base
        Account account = accountRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable : " + username));

        // 2. On le "traduit" pour Spring Security
        return User.withUsername(account.getUsername())
                .password(account.getPassword())               // mot de passe chiffré (BCrypt)
                .roles(String.valueOf(account.getRole()))      // "ADMIN" ou "USER"
                .disabled(account.getStatus() == AccountStatus.DISABLED) // compte désactivé = refusé
                .build();
    }
}