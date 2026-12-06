package ma.smartgeo.api.dto;

import java.time.Instant;

/**
 * What the phone sends to POST /api/positions.
 * No userId: the user comes from the login token, so a phone can't send positions for someone else.
 */
public record PositionRequest(
        Double latitude,
        Double longitude,
        Float accuracy,
        Float speed,
        Float bearing,
        Instant recordedAt,
        Integer battery) {
}