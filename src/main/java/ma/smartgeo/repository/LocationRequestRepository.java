package ma.smartgeo.repository;

import ma.smartgeo.entity.LocationRequest;
import ma.smartgeo.entity.RequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface LocationRequestRepository extends JpaRepository<LocationRequest, Long> {

    /** Requests page: history, newest first. */
    List<LocationRequest> findAllByOrderByRequestedAtDesc();

    /** Android app: the requests sent to one user, newest first. */
    List<LocationRequest> findByUserIdOrderByRequestedAtDesc(Long userId);

    /** Android home screen: the last request sent to a user. */
    Optional<LocationRequest> findTopByUserIdOrderByRequestedAtDesc(Long userId);

    /** Requests still waiting for too long (to mark them EXPIRED). */
    List<LocationRequest> findByStatusInAndRequestedAtBefore(Collection<RequestStatus> statuses, Instant before);

    /** Demo data: is this position linked to a request (then it must not be deleted)? */
    boolean existsByPositionId(Long positionId);
}