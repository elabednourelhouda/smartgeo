package ma.smartgeo.api.dto;

/** Body of POST / PUT /api/missions (admin). Dates "yyyy-MM-dd", time "HH:mm". */
public record MissionRequest(
        Long userId,
        String title,
        String description,
        String address,
        Double latitude,
        Double longitude,
        Integer radiusMeters,
        String scheduledDate,
        String plannedTime
) {
}