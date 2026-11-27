package ma.smartgeo.api.dto;

/** What the web admin and the phone send for position requests. */
public final class LocationRequestBodies {

    private LocationRequestBodies() {
    }

    /** Web admin → POST /api/location-requests : { "userId": 2 } */
    public record Create(Long userId) {
    }

    /** Phone → PUT /api/location-requests/{id}/status : { "status": "TRANSMITTED", "positionId": 12 } */
    public record StatusUpdate(String status, Long positionId) {
    }
}