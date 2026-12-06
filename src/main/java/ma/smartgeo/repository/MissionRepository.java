package ma.smartgeo.repository;

import ma.smartgeo.entity.Mission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface MissionRepository extends JpaRepository<Mission, Long> {

    /** An agent's missions for one day (for the app's "Ma journée"). */
    List<Mission> findByUserIdAndScheduledDateOrderByPlannedTimeAsc(Long userId, LocalDate date);

    /** All missions of one day (for the admin). */
    List<Mission> findByScheduledDateOrderByPlannedTimeAsc(LocalDate date);
}