package ma.smartgeo.demo;

import ma.smartgeo.entity.Account;
import ma.smartgeo.entity.AccountStatus;
import ma.smartgeo.entity.Admin;
import ma.smartgeo.entity.LocationRequest;
import ma.smartgeo.entity.Message;
import ma.smartgeo.entity.Position;
import ma.smartgeo.entity.RequestStatus;
import ma.smartgeo.entity.Schedule;
import ma.smartgeo.entity.User;
import ma.smartgeo.repository.AccountRepository;
import ma.smartgeo.repository.LocationRequestRepository;
import ma.smartgeo.repository.MessageRepository;
import ma.smartgeo.repository.PositionRepository;
import ma.smartgeo.repository.ScheduleRepository;
import ma.smartgeo.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

/**
 * Demo data, after AdminInitializer (Malak) has created the admin account (id 1).
 * - First start (no users yet): accounts, schedules, messages, requests.
 * - EVERY start: fresh positions, so the map shows the 3 statuses
 *   (Ali = Partage actif, Malak = En pause, Nora = Position ancienne).
 *   Tip for the demo: restart the server just before presenting (positions get "old" after 15 min).
 */
@Component
public class DemoDataLoader {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    /** Demo-only password for the test accounts (stored hashed with BCrypt). */
    private static final String DEMO_PASSWORD = "demo1234";

    /** Ali's little trip in Casablanca (8 points, one every 5 minutes, the last one = now). */
    private static final double[][] ALI_ROUTE = {
            {33.5873, -7.6326}, {33.5895, -7.6290}, {33.5920, -7.6255}, {33.5942, -7.6221},
            {33.5960, -7.6185}, {33.5978, -7.6150}, {33.5995, -7.6112}, {33.6010, -7.6075}
    };

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final PositionRepository positionRepository;
    private final ScheduleRepository scheduleRepository;
    private final MessageRepository messageRepository;
    private final LocationRequestRepository locationRequestRepository;
    private final PasswordEncoder passwordEncoder;

    public DemoDataLoader(AccountRepository accountRepository,
                          UserRepository userRepository,
                          PositionRepository positionRepository,
                          ScheduleRepository scheduleRepository,
                          MessageRepository messageRepository,
                          LocationRequestRepository locationRequestRepository,
                          PasswordEncoder passwordEncoder) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.positionRepository = positionRepository;
        this.scheduleRepository = scheduleRepository;
        this.messageRepository = messageRepository;
        this.locationRequestRepository = locationRequestRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void load() {
        Account adminAccount = accountRepository.findByUsername("admin").orElse(null);
        if (!(adminAccount instanceof Admin admin)) {
            log.warn("No admin account found, demo data skipped.");
            return;
        }

        boolean firstStart = userRepository.count() == 0;
        if (firstStart) {
            createAccounts();
        }

        User ali = findUser("ali");
        User malak = findUser("malak");
        User nora = findUser("nora");
        if (ali == null || malak == null || nora == null) {
            log.info("Demo users not found (renamed or deleted): no fresh positions.");
            return;
        }

        Position aliLast = refreshPositions(ali, malak, nora);

        if (firstStart) {
            createSchedulesMessagesRequests(admin, ali, malak, nora, aliLast);
            log.info("Demo data inserted: 4 users, schedules, 6 messages, 2 requests.");
        }
        log.info("Fresh demo positions: Ali = Partage actif, Malak = En pause, Nora = Position ancienne.");
    }

    // ===== Every start: fresh positions =====

    private Position refreshPositions(User ali, User malak, User nora) {
        Instant now = Instant.now();

        // Ali: trip of the last 35 minutes, last point = now → "Partage actif"
        ali.setSharingEnabled(true);
        Position aliLast = null;
        for (int i = 0; i < ALI_ROUTE.length; i++) {
            Instant when = now.minus(Duration.ofMinutes(35L - 5L * i));
            aliLast = newPosition(ali, ALI_ROUTE[i][0], ALI_ROUTE[i][1], 8.5f, when);
        }

        // Malak: in the city center 2 minutes ago, sharing paused → "En pause"
        newPosition(malak, 33.5731, -7.5898, 0f, now.minus(Duration.ofMinutes(2)));
        malak.setSharingEnabled(false);

        // Nora: last position 3 hours ago → "Position ancienne"
        nora.setSharingEnabled(true);
        newPosition(nora, 33.5650, -7.6600, 0f, now.minus(Duration.ofHours(3)));

        return aliLast;
    }

    // ===== First start only =====

    private void createAccounts() {
        String hash = passwordEncoder.encode(DEMO_PASSWORD);
        newUser("Ali Benali", "ali", "0612345678", hash, AccountStatus.ACTIVE);
        newUser("Malak Zerhouni", "malak", "0623456789", hash, AccountStatus.ACTIVE);
        newUser("Nora El Abed", "nora", "0634567890", hash, AccountStatus.ACTIVE);
        newUser("Omar Tazi", "omar", "0645678901", hash, AccountStatus.DISABLED);
    }

    private void createSchedulesMessagesRequests(Admin admin, User ali, User malak, User nora, Position aliLast) {
        Instant now = Instant.now();

        // Schedules (Mon-Fri, 08:00-18:00, every 30 s)
        newSchedule(ali);
        newSchedule(malak);
        newSchedule(nora);

        // Messages (3 unread for the admin)
        newMessage(admin, ali, "Bonjour Ali, tu es bien arrivé sur le chantier ?", now);
        newMessage(ali, admin, "Oui, je suis sur place depuis 9h.", now);
        newMessage(ali, admin, "Le PV est signé, je vous envoie la photo.", null);
        newMessage(ali, admin, "Je pars vers le prochain site.", null);
        newMessage(admin, malak, "Malak, peux-tu passer au bureau cet après-midi ?", now);
        newMessage(malak, admin, "D'accord, vers 15h.", null);

        // Location requests
        LocationRequest answered = new LocationRequest();
        answered.setAdmin(admin);
        answered.setUser(ali);
        answered.setStatus(RequestStatus.TRANSMITTED);
        answered.setRespondedAt(now);
        answered.setPosition(aliLast);
        locationRequestRepository.save(answered);

        LocationRequest expired = new LocationRequest();
        expired.setAdmin(admin);
        expired.setUser(nora);
        expired.setStatus(RequestStatus.EXPIRED);
        locationRequestRepository.save(expired);
    }

    // ===== Helpers =====

    private User findUser(String username) {
        return accountRepository.findByUsername(username)
                .filter(User.class::isInstance)
                .map(User.class::cast)
                .orElse(null);
    }

    private void newUser(String name, String username, String phone, String passwordHash, AccountStatus status) {
        User user = new User();
        user.setName(name);
        user.setUsername(username);
        user.setPhone(phone);
        user.setPassword(passwordHash);
        user.setStatus(status);
        userRepository.save(user);
    }

    private Position newPosition(User user, double lat, double lon, float speed, Instant recordedAt) {
        Position p = new Position();
        p.setUser(user);
        p.setLatitude(lat);
        p.setLongitude(lon);
        p.setAccuracy(8f);
        p.setSpeed(speed);
        p.setBearing(45f);
        p.setRecordedAt(recordedAt);
        return positionRepository.save(p);
    }

    private void newSchedule(User user) {
        Schedule s = new Schedule();
        s.setUser(user);
        s.setStartTime(LocalTime.of(8, 0));
        s.setEndTime(LocalTime.of(18, 0));
        s.setDays("MON,TUE,WED,THU,FRI");
        s.setFrequency(30);
        s.setEnabled(true);
        scheduleRepository.save(s);
    }

    private void newMessage(Account from, Account to, String content, Instant readAt) {
        Message m = new Message();
        m.setSender(from);
        m.setReceiver(to);
        m.setContent(content);
        m.setReadAt(readAt);
        messageRepository.save(m);
    }
}