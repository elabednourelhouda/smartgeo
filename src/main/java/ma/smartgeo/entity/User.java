package ma.smartgeo.entity;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** Field user with the Android app (Utilisateur in the class diagram). */
@Entity
@DiscriminatorValue("USER")
public class User extends Account {

    @Override
    public String getRole() {
        return "USER";
    }
}