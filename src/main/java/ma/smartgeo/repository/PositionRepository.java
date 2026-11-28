package ma.smartgeo.repository;

import ma.smartgeo.entity.Position;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PositionRepository extends JpaRepository<Position, Long> {

    /** Trips page: positions of one user between two dates, oldest first. */
    List<Position> findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(Long userId, Instant from, Instant to);

    /** Map + dashboard: the latest position of one user. */
    Optional<Position> findTopByUserIdOrderByRecordedAtDesc(Long userId);

    /** Anti-duplicates: was this point already received? */
    boolean existsByUserIdAndRecordedAt(Long userId, Instant recordedAt);

    /** Anti-duplicates: the point already received (when the phone re-sends after being offline). */
    Optional<Position> findByUserIdAndRecordedAt(Long userId, Instant recordedAt);
}