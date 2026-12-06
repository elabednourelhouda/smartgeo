package ma.smartgeo.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Web page "Missions" (admin only, like every web page). */
@Controller
public class MissionPageController {

    @GetMapping("/missions")
    public String missions() {
        return "missions";
    }
}