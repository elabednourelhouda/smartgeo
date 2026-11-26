package ma.smartgeo.api;

import ma.smartgeo.api.dto.DashboardResponse;
import ma.smartgeo.entity.Account;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/** Admin dashboard counters. Admin-only (everything under /api/admin). */
@RestController
@RequestMapping("/api/admin")
public class AdminDashboardController {

    private final DashboardService dashboardService;
    private final AccountRepository accountRepository;

    public AdminDashboardController(DashboardService dashboardService,
                                    AccountRepository accountRepository) {
        this.dashboardService = dashboardService;
        this.accountRepository = accountRepository;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(Principal principal) {
        Long adminId = accountRepository.findByUsername(principal.getName())
                .map(Account::getId)
                .orElseThrow();
        return dashboardService.getDashboard(adminId);
    }
}