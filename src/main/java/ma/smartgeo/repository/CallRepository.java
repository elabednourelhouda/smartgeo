package ma.smartgeo.repository;

import ma.smartgeo.entity.Call;
import ma.smartgeo.entity.CallStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CallRepository extends JpaRepository<Call, Long> {

    /** Phone: the newest call to this user with the given status (e.g. RINGING). */
    Optional<Call> findTopByUserIdAndStatusOrderByCreatedAtDesc(Long userId, CallStatus status);

    /** Is a call already ringing or running for this user? */
    boolean existsByUserIdAndStatusIn(Long userId, Collection<CallStatus> statuses);

    /** Calls left in a status for too long (RINGING → MISSED, ACCEPTED → ENDED). */
    List<Call> findByStatusAndCreatedAtBefore(CallStatus status, Instant before);
}
