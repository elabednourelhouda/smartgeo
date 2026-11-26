package ma.smartgeo.repository;

import ma.smartgeo.entity.LocationRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LocationRequestRepository extends JpaRepository<LocationRequest, Long> {

    /** Requests page: history, newest first. */
    List<LocationRequest> findAllByOrderByRequestedAtDesc();

    /** Android home screen: the last request sent to a user. */
    Optional<LocationRequest> findTopByUserIdOrderByRequestedAtDesc(Long userId);
}