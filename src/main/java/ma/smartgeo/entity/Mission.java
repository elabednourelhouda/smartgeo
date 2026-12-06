package ma.smartgeo.entity;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * A mission assigned by the admin to an agent (User) for a given day:
 * a place to go to (address + GPS point) and a task to do there.
 */
@Entity
@Table(name = "missions")
public class Mission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(length = 1000)
    private String description;

    @Column(length = 255)
    private String address;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    /** Distance (meters) under which the agent is automatically checked in. */
    @Column(name = "radius_meters", nullable = false)
    private int radiusMeters = 100;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "scheduled_date", nullable = false)
    private LocalDate scheduledDate;

    /** Planned time of arrival (optional). */
    @Column(name = "planned_time")
    private LocalTime plannedTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MissionStatus status = MissionStatus.TODO;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "arrived_at")
    private Instant arrivedAt;

    /** true = check-in done by the GPS (geofence), false = button pressed by the agent. */
    @Column(name = "auto_check_in", nullable = false)
    private boolean autoCheckIn = false;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** Photo proof (URL served by /api/files/...). */
    @Column(name = "proof_url", length = 500)
    private String proofUrl;

    @Column(name = "proof_latitude")
    private Double proofLatitude;

    @Column(name = "proof_longitude")
    private Double proofLongitude;

    /** Short report written by the agent when finishing. */
    @Column(length = 1000)
    private String report;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }

    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }

    public int getRadiusMeters() { return radiusMeters; }
    public void setRadiusMeters(int radiusMeters) { this.radiusMeters = radiusMeters; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public LocalDate getScheduledDate() { return scheduledDate; }
    public void setScheduledDate(LocalDate scheduledDate) { this.scheduledDate = scheduledDate; }

    public LocalTime getPlannedTime() { return plannedTime; }
    public void setPlannedTime(LocalTime plannedTime) { this.plannedTime = plannedTime; }

    public MissionStatus getStatus() { return status; }
    public void setStatus(MissionStatus status) { this.status = status; }

    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

    public Instant getArrivedAt() { return arrivedAt; }
    public void setArrivedAt(Instant arrivedAt) { this.arrivedAt = arrivedAt; }

    public boolean isAutoCheckIn() { return autoCheckIn; }
    public void setAutoCheckIn(boolean autoCheckIn) { this.autoCheckIn = autoCheckIn; }

    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }

    public String getProofUrl() { return proofUrl; }
    public void setProofUrl(String proofUrl) { this.proofUrl = proofUrl; }

    public Double getProofLatitude() { return proofLatitude; }
    public void setProofLatitude(Double proofLatitude) { this.proofLatitude = proofLatitude; }

    public Double getProofLongitude() { return proofLongitude; }
    public void setProofLongitude(Double proofLongitude) { this.proofLongitude = proofLongitude; }

    public String getReport() { return report; }
    public void setReport(String report) { this.report = report; }

    public Instant getCreatedAt() { return createdAt; }
}