package ma.smartgeo.entity;

import jakarta.persistence.*;
import java.time.LocalTime;

/** Tracking period of a user: start/end time, days of the week, sending frequency. */
@Entity
@Table(name = "schedules")
public class Schedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private LocalTime startTime;

    @Column(nullable = false)
    private LocalTime endTime;

    /** Days separated by commas, e.g. "MON,TUE,WED,THU,FRI". */
    @Column(nullable = false, length = 30)
    private String days;

    /** Seconds between two GPS points. */
    @Column(nullable = false)
    private int frequency = 30;

    @Column(nullable = false)
    private boolean enabled = true;

    public Long getId() { return id; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }

    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }

    public String getDays() { return days; }
    public void setDays(String days) { this.days = days; }

    public int getFrequency() { return frequency; }
    public void setFrequency(int frequency) { this.frequency = frequency; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}