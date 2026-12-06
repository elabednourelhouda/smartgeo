package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Position;

import java.time.Instant;

/** A position as sent to the web map (same format as mock/positions-latest.json). */
public record PositionResponse(
        Long id,
        Long userId,
        String userName,
        double latitude,
        double longitude,
        Float accuracy,
        Float speed,
        Float bearing,
        Instant recordedAt,
        String sharingStatus,
        Integer battery) {

    public static PositionResponse from(Position p, String sharingStatus) {
        return new PositionResponse(
                p.getId(),
                p.getUser().getId(),
                p.getUser().getName(),
                p.getLatitude(),
                p.getLongitude(),
                p.getAccuracy(),
                p.getSpeed(),
                p.getBearing(),
                p.getRecordedAt(),
                sharingStatus,
                p.getBattery());
    }
}