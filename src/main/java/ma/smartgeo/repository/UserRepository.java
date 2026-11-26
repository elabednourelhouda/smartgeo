package ma.smartgeo.repository;

import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Field users only (not admins). Login by username is in AccountRepository (Malak). */
public interface UserRepository extends JpaRepository<User, Long> {

    /** Users page: list sorted by name. */
    List<User> findAllByOrderByNameAsc();

    /** Dashboard: number of active / disabled accounts. */
    long countByStatus(AccountStatus status);
}