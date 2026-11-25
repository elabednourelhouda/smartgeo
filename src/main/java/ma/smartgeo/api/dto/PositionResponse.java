package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Position;

import java.time.Instant;

/**
 * Position renvoyée à la carte web (format du contrat avec Nora).
 * sharingStatus : "SHARING", "PAUSED" ou "STALE" (rempli seulement pour /latest)
 */
public record PositionResponse(
        Long id,
        Long userId,
        String userName,
        Double latitude,
        Double longitude,
        Double accuracy,
        Double speed,
        Double bearing,
        Instant recordedAt,
        String sharingStatus
) {

    /** Transforme une position de la base en réponse JSON. */
    public static PositionResponse from(Position p, String sharingStatus) {
        return new PositionResponse(
                p.getId(),
                p.getUser().getId(),
                p.getUser().getName(),
                p.getLatitude(),
                p.getLongitude(),
                toDouble(p.getAccuracy()),
                toDouble(p.getSpeed()),
                toDouble(p.getBearing()),
                p.getRecordedAt(),
                sharingStatus
        );
    }

    private static Double toDouble(Float value) {
        return value == null ? null : value.doubleValue();
    }
}