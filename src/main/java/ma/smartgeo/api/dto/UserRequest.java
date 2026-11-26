package ma.smartgeo.api.dto;

/**
 * What the web admin sends to create or edit a user.
 * password: required for a new user; empty = unchanged when editing.
 * status: "ACTIVE" or "DISABLED".
 */
public record UserRequest(
        String name,
        String username,
        String phone,
        String password,
        String status) {
}