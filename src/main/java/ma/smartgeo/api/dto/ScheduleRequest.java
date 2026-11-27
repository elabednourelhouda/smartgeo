package ma.smartgeo.api.dto;

/**
 * What the web admin (or the app) sends to create / edit a tracking schedule.
 * startTime / endTime: "HH:mm". days: "MON,TUE,...". frequency: seconds.
 */
public record ScheduleRequest(
        Long userId,
        String startTime,
        String endTime,
        String days,
        Integer frequency,
        Boolean enabled) {
}