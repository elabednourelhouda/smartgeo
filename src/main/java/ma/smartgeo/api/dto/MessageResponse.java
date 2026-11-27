package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Message;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** A message (same format as mock/messages.json, plus fileName for attachments). */
public record MessageResponse(
        Long id,
        Long senderId,
        Long receiverId,
        String content,
        String fileUrl,
        String fileName,
        Instant sentAt,
        Instant readAt) {

    public static MessageResponse from(Message m) {
        return new MessageResponse(
                m.getId(),
                m.getSender().getId(),
                m.getReceiver().getId(),
                m.getContent(),
                m.getFileUrl(),
                fileNameOf(m.getFileUrl()),
                m.getSentAt(),
                m.getReadAt());
    }

    /** "/api/files/abc/pv.pdf" → "pv.pdf" */
    public static String fileNameOf(String fileUrl) {
        if (fileUrl == null) {
            return null;
        }
        String last = fileUrl.substring(fileUrl.lastIndexOf('/') + 1);
        return URLDecoder.decode(last, StandardCharsets.UTF_8);
    }
}