package ma.smartgeo.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {

    // Opening "/" or "/dashboard" shows templates/dashboard.html
    @GetMapping({"/", "/dashboard"})
    public String dashboard() {
        return "dashboard";
    }
}