package ma.smartgeo.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Who the agents can call from the app ("Appeler l'administrateur"). */
@RestController
@RequestMapping("/api/contact")
public class ContactController {

    public record Contact(String name, String phone) {
    }

    private final String phone;

    public ContactController(@Value("${smartgeo.admin-phone:+212 522 00 00 00}") String phone) {
        this.phone = phone;
    }

    @GetMapping
    public Contact admin() {
        return new Contact("Administrateur", phone);
    }
}
