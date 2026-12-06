package ma.smartgeo.entity;

/**
 * Life cycle of a mission:
 * TODO (à faire) → ON_THE_WAY (en route) → ON_SITE (sur place) → DONE (terminée).
 * CANCELLED = cancelled by the admin.
 */
public enum MissionStatus {
    TODO,
    ON_THE_WAY,
    ON_SITE,
    DONE,
    CANCELLED
}