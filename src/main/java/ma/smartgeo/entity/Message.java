package ma.smartgeo.entity;

import jakarta.persistence.*;
import java.time.Instant;

/** Message between the admin and a user, with an optional attached file. */
@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private Account sender;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receiver_id", nullable = false)
    private Account receiver;

    /** Text of the message (can be empty if there is only a file). */
    @Column(length = 2000)
    private String content;

    /** Link to the attached file (photo of a report, PV...), or null. */
    private String fileUrl;

    @Column(nullable = false, updatable = false)
    private Instant sentAt = Instant.now();

    /** When the receiver read it; null = not read yet. */
    private Instant readAt;

    public Long getId() { return id; }

    public Account getSender() { return sender; }
    public void setSender(Account sender) { this.sender = sender; }

    public Account getReceiver() { return receiver; }
    public void setReceiver(Account receiver) { this.receiver = receiver; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }

    public Instant getSentAt() { return sentAt; }

    public Instant getReadAt() { return readAt; }
    public void setReadAt(Instant readAt) { this.readAt = readAt; }
}