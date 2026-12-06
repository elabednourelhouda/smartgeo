package ma.smartgeo.api.dto;

import ma.smartgeo.entity.Call;

import java.time.Instant;

/** A video call, with the WebRTC offer and answer (null until the phone answers). */
public record CallResponse(
        Long id,
        Long adminId,
        Long userId,
        String userName,
        String status,
        String offer,
        String answer,
        Instant createdAt,
        Instant answeredAt,
        Instant endedAt) {

    public static CallResponse from(Call c) {
        return new CallResponse(
                c.getId(),
                c.getAdmin().getId(),
                c.getUser().getId(),
                c.getUser().getName(),
                c.getStatus().name(),
                c.getOffer(),
                c.getAnswer(),
                c.getCreatedAt(),
                c.getAnsweredAt(),
                c.getEndedAt());
    }
}
