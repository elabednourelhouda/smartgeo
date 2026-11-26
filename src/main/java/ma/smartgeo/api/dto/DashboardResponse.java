package ma.smartgeo.api.dto;

/** Answer of GET /api/admin/dashboard (same format as mock/dashboard.json). */
public record DashboardResponse(
        long totalUsers,
        long sharing,
        long paused,
        long stale,
        long unreadMessages) {
}