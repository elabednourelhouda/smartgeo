package ma.smartgeo.entity;

/** Life cycle of a position request sent by the admin. */
public enum RequestStatus {
    PENDING,      // sent, waiting for the phone
    DELIVERED,    // the phone received it
    TRANSMITTED,  // the phone sent back its position
    REFUSED,      // sharing is paused
    EXPIRED       // no answer in time / position too old
}