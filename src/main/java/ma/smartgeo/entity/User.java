package ma.smartgeo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** Field user with the Android app (Utilisateur in the class diagram). */
@Entity
@DiscriminatorValue("USER")
public class User extends Account {

    /**
     * false = the user paused position sharing in the app.
     * Nullable because admins share the same "users" table; null counts as true.
     */
    @Column(name = "sharing_enabled")
    private Boolean sharingEnabled = true;

    @Override
    public String getRole() {
        return "USER";
    }

    public boolean isSharingEnabled() {
        return sharingEnabled == null || sharingEnabled;
    }

    public void setSharingEnabled(boolean sharingEnabled) {
        this.sharingEnabled = sharingEnabled;
    }
}