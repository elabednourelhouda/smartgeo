package ma.smartgeo.api.dto;

/** What the web admin and the phone send for video calls. */
public final class CallBodies {

    private CallBodies() {
    }

    /** Web admin → POST /api/calls : { "userId": 2, "offer": "v=0..." } */
    public record Create(Long userId, String offer) {
    }

    /** Phone → PUT /api/calls/{id}/answer : { "answer": "v=0..." } */
    public record Answer(String answer) {
    }
}
