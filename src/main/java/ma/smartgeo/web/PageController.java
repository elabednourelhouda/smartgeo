package ma.smartgeo.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class PageController {

    @GetMapping({"/", "/dashboard"})
    public String dashboard() { return "dashboard"; }

    @GetMapping("/map")
    public String map() { return "map"; }

    @GetMapping("/trips")
    public String trips() { return "trips"; }

    @GetMapping("/requests")
    public String requests() { return "requests"; }

    @GetMapping("/messages")
    public String messages() { return "messages"; }

    @GetMapping("/users")
    public String users() { return "users"; }

    @GetMapping("/login")
    public String login() { return "login"; }

    // TEMPORARY: until Malak adds Spring Security, "Se connecter" just opens the dashboard.
    // When Security is added, it handles POST /login itself and this method is never called.
    @PostMapping("/login")
    public String fakeLogin() { return "redirect:/dashboard"; }
}