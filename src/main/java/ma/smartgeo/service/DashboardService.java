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
        Instant limit = Instant.now().minus(STALE_AFTER);
        long total = 0;
        long sharing = 0;
        long stale = 0;

        for (User user : userRepository.findAll()) {
            if (user.getStatus() != AccountStatus.ACTIVE) {
                continue; // disabled accounts are not counted
            }
            total++;
            boolean recent = positionRepository.findTopByUserIdOrderByRecordedAtDesc(user.getId())
                    .map(p -> p.getRecordedAt().isAfter(limit))
                    .orElse(false);
            if (recent) {
                sharing++;
            } else {
                stale++;
            }
        }

        long unread = messageRepository.countByReceiverIdAndReadAtIsNull(adminId);

        // TODO: count paused users once User.sharingEnabled (branch malak/positions) is merged.
        return new DashboardResponse(total, sharing, 0, stale, unread);
    }
}