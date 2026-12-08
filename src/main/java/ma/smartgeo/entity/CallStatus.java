package ma.smartgeo.entity;

/** Life cycle of a video call from the admin to a user. */
public enum CallStatus {
    RINGING,   // sent, the phone is ringing
    ACCEPTED,  // the user answered: the video is running
    REFUSED,   // the user declined
    ENDED,     // one side hung up
    MISSED     // no answer in time
}
