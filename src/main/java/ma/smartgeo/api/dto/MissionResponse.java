package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Mission;

import java.time.Instant;
import java.time.format.DateTimeFormatter;

/** A mission as seen by the web page and the app. late = planned time passed and agent not there yet. */
public record MissionResponse(
        Long id,
        Long userId,
        String userName,
        String title,
        String description,
        String address,
        double latitude,
        double longitude,
        int radiusMeters,
        String scheduledDate,
        String plannedTime,
        String status,
        Instant startedAt,
        Instant arrivedAt,
        boolean autoCheckIn,
        Instant completedAt,
        String proofUrl,
        String report,
        boolean late
) {
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public static MissionResponse from(Mission m, boolean late) {
        return new MissionResponse(
                m.getId(),
                m.getUser().getId(),
                m.getUser().getName(),
                m.getTitle(),
                m.getDescription(),
                m.getAddress(),
                m.getLatitude(),
                m.getLongitude(),
                m.getRadiusMeters(),
                m.getScheduledDate().toString(),
                m.getPlannedTime() == null ? null : m.getPlannedTime().format(HH_MM),
                m.getStatus().name(),
                m.getStartedAt(),
                m.getArrivedAt(),
                m.isAutoCheckIn(),
                m.getCompletedAt(),
                m.getProofUrl(),
                m.getReport(),
                late
        );
    }
}