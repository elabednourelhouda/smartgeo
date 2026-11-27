package ma.smartgeo.api.dto;

import ma.smartgeo.entity.LocationRequest;

import java.time.Instant;

/** A position request (same format as mock/location-requests.json). */
public record LocationRequestResponse(
        Long id,
        Long adminId,
        Long userId,
        String userName,
        Instant requestedAt,
        String status,
        Instant respondedAt,
        Long positionId) {

    public static LocationRequestResponse from(LocationRequest r) {
        return new LocationRequestResponse(
                r.getId(),
                r.getAdmin().getId(),
                r.getUser().getId(),
                r.getUser().getName(),
                r.getRequestedAt(),
                r.getStatus().name(),
                r.getRespondedAt(),
                r.getPosition() == null ? null : r.getPosition().getId());
    }
}