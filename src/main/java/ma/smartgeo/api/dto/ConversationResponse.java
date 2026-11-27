package ma.smartgeo.api.dto;

import java.time.Instant;

/** One line of the conversation list (same format as mock/conversations.json). */
public record ConversationResponse(
        Long userId,
        String userName,
        String lastMessage,
        Instant lastSentAt,
        long unreadCount) {
}