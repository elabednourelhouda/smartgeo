package ma.smartgeo.api.dto;

/** Sharing state of the logged-in user (Android "Position" screen). lastPosition can be null. */
public record SharingResponse(
        boolean sharingEnabled,
        String sharingStatus,
        PositionResponse lastPosition) {

    /** What the app sends to PUT /api/positions/sharing : { "enabled": false } */
    public record Update(Boolean enabled) {
    }
}