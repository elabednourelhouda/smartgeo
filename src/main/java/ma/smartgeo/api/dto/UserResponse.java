package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Account;

import java.time.Instant;

/** A user as sent to the web admin (same format as mock/users.json). The password is never sent. */
public record UserResponse(
        Long id,
        String name,
        String username,
        String phone,
        String status,
        String role,
        Instant createdAt) {

    public static UserResponse from(Account account) {
        return new UserResponse(
                account.getId(),
                account.getName(),
                account.getUsername(),
                account.getPhone(),
                account.getStatus().name(),
                account.getRole(),
                account.getCreatedAt());
    }
}