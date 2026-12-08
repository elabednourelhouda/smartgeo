package ma.smartgeo.entity;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * Video call: the admin (web) calls a user (app).
 * The WebRTC offer and answer are complete SDP texts (non-trickle ICE), exchanged through this table.
 */
@Entity
@Table(name = "calls")
public class Call {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    private Admin admin;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CallStatus status = CallStatus.RINGING;

    /** WebRTC offer (SDP) sent by the admin's browser. */
    @Lob
    @Column(nullable = false)
    private String offer;

    /** WebRTC answer (SDP) sent by the phone; null until ACCEPTED. */
    @Lob
    private String answer;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /** When the user accepted or refused; null while RINGING. */
    private Instant answeredAt;

    /** When the call stopped (ENDED, MISSED, REFUSED). */
    private Instant endedAt;

    public Long getId() { return id; }

    public Admin getAdmin() { return admin; }
    public void setAdmin(Admin admin) { this.admin = admin; }

    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }

    public CallStatus getStatus() { return status; }
    public void setStatus(CallStatus status) { this.status = status; }

    public String getOffer() { return offer; }
    public void setOffer(String offer) { this.offer = offer; }

    public String getAnswer() { return answer; }
    public void setAnswer(String answer) { this.answer = answer; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getAnsweredAt() { return answeredAt; }
    public void setAnsweredAt(Instant answeredAt) { this.answeredAt = answeredAt; }

    public Instant getEndedAt() { return endedAt; }
    public void setEndedAt(Instant endedAt) { this.endedAt = endedAt; }
}
