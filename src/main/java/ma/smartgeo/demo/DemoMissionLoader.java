package ma.smartgeo.demo;

import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.Mission;
import ma.smartgeo.entity.MissionStatus;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.repository.MissionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/**
 * Demo missions for today, recreated at every start with times relative to "now"
 * (like the demo positions). Missions created by the admin are never touched.
 */
@Component
public class DemoMissionLoader {

    private static final Logger log = LoggerFactory.getLogger(DemoMissionLoader.class);

    /** Demo data on/off (DEMO_DATA=false in production). */
    @Value("${smartgeo.demo.enabled:true}")
    private boolean demoEnabled;

    private static final Set<String> DEMO_TITLES = Set.of(
            "Relevé des compteurs d'eau",
            "Inspection de l'éclairage public",
            "Remise de documents à la préfecture",
            "Dépôt du courrier à la gare Casa-Port",
            "Contrôle de chantier",
            "Réunion avec le chef de quartier",
            "Audit du marché municipal",
            "Visite d'une école",
            "Livraison de matériel",
            "Collecte des procès-verbaux"
    );

    private final AccountRepository accounts;
    private final MissionRepository missions;

    public DemoMissionLoader(AccountRepository accounts, MissionRepository missions) {
        this.accounts = accounts;
        this.missions = missions;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void load() {
        if (!demoEnabled) {
            log.info("Demo data disabled (smartgeo.demo.enabled=false).");
            return;
        }
        User ali = user("ali");
        User malak = user("malak");
        User nora = user("nora");
        if (ali == null || malak == null || nora == null) {
            log.info("Demo missions skipped: demo users not created yet (restart the server once).");
            return;
        }

        LocalDate today = LocalDate.now();
        for (User u : List.of(ali, malak, nora)) {
            List<Mission> old = missions.findByUserIdAndScheduledDateOrderByPlannedTimeAsc(u.getId(), today)
                    .stream().filter(m -> DEMO_TITLES.contains(m.getTitle())).toList();
            missions.deleteAll(old);
        }

        // Ali: busy day (2 done, 1 late on the way, 2 to do)
        Mission m1 = mission(ali, "Relevé des compteurs d'eau", "Relever les compteurs de l'immeuble.",
                "Twin Center, Bd Zerktouni", 33.5893, -7.6326, -180);
        done(m1, -200, -178, true, -150, "12 compteurs relevés, rien à signaler.");

        Mission m2 = mission(ali, "Inspection de l'éclairage public", "Vérifier les lampadaires de la place.",
                "Place Mohammed V", 33.5928, -7.6191, -90);
        done(m2, -100, -85, false, -60, "2 lampadaires en panne signalés.");

        Mission m3 = mission(ali, "Dépôt du courrier à la gare Casa-Port", "Déposer le courrier recommandé au guichet.",
                "Gare Casa-Port, Bd Mohammed El Hansali", 33.5998, -7.6127, -30);
        m3.setStatus(MissionStatus.ON_THE_WAY);
        m3.setStartedAt(ago(10));

        mission(ali, "Contrôle de chantier", "Contrôler l'avancement des travaux de voirie.",
                "Mosquée Hassan II, Bd de la Corniche", 33.6083, -7.6325, 60);
        mission(ali, "Réunion avec le chef de quartier", "Point mensuel sur les réclamations.",
                "Corniche Aïn Diab", 33.5930, -7.6700, 150);

        // Malak: on site now (sharing paused), 1 to do
        Mission m6 = mission(malak, "Audit du marché municipal", "Contrôle d'hygiène des étals.",
                "Marché Central, Bd Mohammed V", 33.5960, -7.6170, -20);
        m6.setStatus(MissionStatus.ON_SITE);
        m6.setStartedAt(ago(35));
        m6.setArrivedAt(ago(15));
        m6.setAutoCheckIn(true);

        mission(malak, "Visite d'une école", "Inspection des installations électriques.",
                "Lycée Lyautey, Bd Ghandi", 33.5810, -7.6290, 90);

        // Nora: last position 3 h ago, 2 late missions
        mission(nora, "Livraison de matériel", "Livrer les cartons au bureau du Maârif.",
                "Maârif, Bd Bir Anzarane", 33.5830, -7.6390, -120);
        mission(nora, "Collecte des procès-verbaux", "Récupérer les PV signés.",
                "Hay Hassani", 33.5650, -7.6710, -45);

        log.info("Demo missions created for {}", today);
    }

    private User user(String username) {
        Account account = accounts.findByUsername(username).orElse(null);
        return (account instanceof User u) ? u : null;
    }

    private Mission mission(User user, String title, String description, String address,
                            double lat, double lng, int plannedInMinutes) {
        Mission m = new Mission();
        m.setUser(user);
        m.setTitle(title);
        m.setDescription(description);
        m.setAddress(address);
        m.setLatitude(lat);
        m.setLongitude(lng);
        m.setRadiusMeters(100);
        m.setScheduledDate(LocalDate.now());
        m.setPlannedTime(timeIn(plannedInMinutes));
        return missions.save(m);
    }

    private static void done(Mission m, int startedMin, int arrivedMin, boolean auto,
                             int completedMin, String report) {
        m.setStatus(MissionStatus.DONE);
        m.setStartedAt(ago(-startedMin));
        m.setArrivedAt(ago(-arrivedMin));
        m.setAutoCheckIn(auto);
        m.setCompletedAt(ago(-completedMin));
        m.setReport(report);
    }

    /** Time of day "now + minutes", kept inside today (00:05 – 23:55), rounded to 5 min. */
    private static LocalTime timeIn(int minutes) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime t = now.plusMinutes(minutes);
        if (t.toLocalDate().isBefore(now.toLocalDate())) {
            return LocalTime.of(0, 5);
        }
        if (t.toLocalDate().isAfter(now.toLocalDate())) {
            return LocalTime.of(23, 55);
        }
        LocalTime time = t.toLocalTime().withSecond(0).withNano(0);
        return time.withMinute(time.getMinute() / 5 * 5);
    }

    private static Instant ago(int minutes) {
        return Instant.now().minus(Duration.ofMinutes(minutes));
    }
}