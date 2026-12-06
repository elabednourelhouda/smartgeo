package ma.smartgeo.api.dto;

/** Body of PUT /api/missions/{id}/status. auto = true when the GPS checked in by itself. report = agent's short report (DONE). */
public record MissionStatusUpdate(
        String status,
        Double latitude,
        Double longitude,
        Boolean auto,
        String report
) {
}