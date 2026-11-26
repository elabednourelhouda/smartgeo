package ma.smartgeo.repository;

import ma.smartgeo.entity.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    /** Tracking periods of one user. */
    List<Schedule> findByUserId(Long userId);
}