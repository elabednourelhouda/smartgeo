package ma.smartgeo.repository;

import ma.smartgeo.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {

    /** Messaging: all messages between two accounts (both directions), oldest first. */
    @Query("""
           select m from Message m
           where (m.sender.id = :a and m.receiver.id = :b)
              or (m.sender.id = :b and m.receiver.id = :a)
           order by m.sentAt asc
           """)
    List<Message> findConversation(@Param("a") Long accountA, @Param("b") Long accountB);

    /** Dashboard + sidebar badge: unread messages received by an account. */
    long countByReceiverIdAndReadAtIsNull(Long receiverId);

    /** Conversation list: unread messages from one sender to one receiver. */
    long countBySenderIdAndReceiverIdAndReadAtIsNull(Long senderId, Long receiverId);

    /** Mark as read everything a sender sent to a receiver. Call it from a @Transactional service. */
    @Modifying
    @Query("""
           update Message m set m.readAt = :now
           where m.sender.id = :senderId and m.receiver.id = :receiverId and m.readAt is null
           """)
    int markAsRead(@Param("senderId") Long senderId,
                   @Param("receiverId") Long receiverId,
                   @Param("now") Instant now);
}