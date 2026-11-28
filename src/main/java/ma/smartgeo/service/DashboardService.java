package ma.smartgeo.service;

import ma.smartgeo.api.dto.DashboardResponse;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.MessageRepository;
import ma.smartgeo.repository.PositionRepository;
import ma.smartgeo.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/** Counts shown on the admin dashboard. */
@Service
public class DashboardService {

    /** A position older than this is "ancienne" (stale). */
    public static final Duration STALE_AFTER = Duration.ofMinutes(15);

    private final UserRepository userRepository;
    private final PositionRepository positionRepository;
    private final MessageRepository messageRepository;

    public DashboardService(UserRepository userRepository,
                            PositionRepository positionRepository,
                            MessageRepository messageRepository) {
        this.userRepository = userRepository;
        this.positionRepository = positionRepository;
        this.messageRepository = messageRepository;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(Long adminId) {
        Instant now = Instant.now();
        long total = 0;
        long sharing = 0;
        long paused = 0;
        long stale = 0;

        for (User user : userRepository.findAll()) {
            if (user.getStatus() != AccountStatus.ACTIVE) {
                continue; // disabled accounts are not counted
            }
            total++;
            String status = PositionService.sharingStatus(user,
                    positionRepository.findTopByUserIdOrderByRecordedAtDesc(user.getId()).orElse(null), now);
            switch (status) {
                case "SHARING" -> sharing++;
                case "PAUSED" -> paused++;
                default -> stale++;
            }
        }

        long unread = messageRepository.countByReceiverIdAndReadAtIsNull(adminId);
        return new DashboardResponse(total, sharing, paused, stale, unread);
    }
}