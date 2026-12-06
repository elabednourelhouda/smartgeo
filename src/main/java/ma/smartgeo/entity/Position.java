package ma.smartgeo.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * One GPS point sent by a user's phone.
 * The unique constraint (user + recordedAt) prevents duplicates
 * when the phone re-sends positions after being offline.
 */
@Entity
@Table(name = "positions",
        uniqueConstraints = @UniqueConstraint(name = "uk_position_user_time",
                columnNames = {"user_id", "recorded_at"}))
public class Position {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    /** Accuracy in meters. */
    private Float accuracy;

    /** Speed in meters per second (raw Android value). */
    private Float speed;

    /** Direction in degrees (0 = north). */
    private Float bearing;

    /** Phone battery level in % (0–100), null if unknown. */
    private Integer battery;

    /** When the phone collected the point (can be in the past if it was offline). */
    @Column(nullable = false)
    private Instant recordedAt;

    /** When the server received it. */
    @Column(nullable = false, updatable = false)
    private Instant receivedAt = Instant.now();

    public Long getId() { return id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }

    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }

    public Float getAccuracy() { return accuracy; }
    public void setAccuracy(Float accuracy) { this.accuracy = accuracy; }

    public Float getSpeed() { return speed; }
    public void setSpeed(Float speed) { this.speed = speed; }

    public Float getBearing() { return bearing; }
    public void setBearing(Float bearing) { this.bearing = bearing; }

    public Integer getBattery() { return battery; }
    public void setBattery(Integer battery) { this.battery = battery; }

    public Instant getRecordedAt() { return recordedAt; }
    public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }

    public Instant getReceivedAt() { return receivedAt; }
}