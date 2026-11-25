package ma.smartgeo.api.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Position envoyée par le téléphone : POST /api/positions
 * (l'utilisateur n'est pas dans le JSON : on le connaît grâce au badge JWT)
 */
public record PositionRequest(
        @NotNull @DecimalMin("-90")  @DecimalMax("90")  Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        Double accuracy,          // précision en mètres
        Double speed,             // vitesse en m/s (peut être absente)
        Double bearing,           // direction en degrés (peut être absente)
        @NotNull Instant recordedAt   // date de collecte sur le téléphone
) {
}