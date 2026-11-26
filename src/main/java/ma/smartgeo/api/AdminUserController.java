package ma.smartgeo.api;

import ma.smartgeo.api.dto.UserResponse;
import ma.smartgeo.repository.UserRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** User management for the web admin. Admin-only (everything under /api/admin). */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final UserRepository userRepository;

    public AdminUserController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Users page: all field users, sorted by name. */
    @GetMapping
    public List<UserResponse> list() {
        return userRepository.findAllByOrderByNameAsc().stream()
                .map(UserResponse::from)
                .toList();
    }
}