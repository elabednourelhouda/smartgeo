package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Schedule;

/** A tracking schedule (same format as mock/schedules.json). */
public record ScheduleResponse(
        Long id,
        Long userId,
        String startTime,
        String endTime,
        String days,
        int frequency,
        boolean enabled) {

    public static ScheduleResponse from(Schedule s) {
        return new ScheduleResponse(
                s.getId(),
                s.getUser().getId(),
                s.getStartTime().toString(),
                s.getEndTime().toString(),
                s.getDays(),
                s.getFrequency(),
                s.isEnabled());
    }
}