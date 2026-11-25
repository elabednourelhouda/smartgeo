package ma.smartgeo.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** Administrator using the web interface (Administrateur in the class diagram). */
@Entity
@DiscriminatorValue("ADMIN")
public class Admin extends Account {

    @Override
    public String getRole() {
        return "ADMIN";
    }
}