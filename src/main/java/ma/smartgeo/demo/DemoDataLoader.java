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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Demo data, after AdminInitializer (Malak) has created the admin account (id 1).
 * - First start (no users yet): accounts, schedules, messages, requests.
 * - EVERY start: fresh positions for today (old demo points of today are removed first),
 *   consistent with the demo missions, so the map shows the 3 statuses
 *   (Ali = Partage actif, Malak = En pause, Nora = Position ancienne).
 *   Tip for the demo: restart the server just before presenting (positions get "old" after 15 min).
 */
@Component
public class DemoDataLoader {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    /** Demo data on/off (DEMO_DATA=false in production). */
    @Value("${smartgeo.demo.enabled:true}")
    private boolean demoEnabled;

    /** Demo-only password for the test accounts (stored hashed with BCrypt). */
    private static final String DEMO_PASSWORD = "demo1234";

    /** Demo positions are recognizable by these exact values (a real phone never sends both). */
    private static final float DEMO_ACCURACY = 8f;
    private static final float DEMO_BEARING = 45f;
    // Places of the demo day, same as the demo missions in DemoMissionLoader (latitude, longitude)
    private static final double[] OFFICE = {33.5862, -7.6195};
    private static final double[] TWIN_CENTER = {33.5893, -7.6326};          // Ali's mission 1
    private static final double[] CAFE_MAARIF = {33.5869, -7.6352};          // Ali's unplanned stop
    private static final double[] PLACE_MOHAMMED_V = {33.5928, -7.6191};     // Ali's mission 2
    private static final double[] CASA_PORT = {33.5998, -7.6127};            // Ali's mission 3 (on his way, late)
    private static final double[] MALAK_START = {33.5898, -7.6108};
    private static final double[] MARCHE_CENTRAL = {33.5960, -7.6170};       // Malak's mission
    private static final double[] MAARIF = {33.5830, -7.6390};               // Nora's mission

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
        if (!demoEnabled) {
            log.info("Demo data disabled (smartgeo.demo.enabled=false).");
            return;
        }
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
        // Remove today's demo points from previous starts (real GPS points are kept)
        clearTodayDemoPositions(ali, malak, nora);

        // Ali: whole day consistent with his missions, on real roads, last point = now → "Partage actif"
        ali.setSharingEnabled(true);
        DemoDay aliDay = new DemoDay()
                .stay(OFFICE, -215, -205)
                .drive(OFFICE, TWIN_CENTER, -205, -178, 1, false)
                .stay(TWIN_CENTER, -178, -145)                    // mission 1 (auto check-in)
                .drive(TWIN_CENTER, CAFE_MAARIF, -145, -140, 1, false)
                .stay(CAFE_MAARIF, -140, -105)                    // 35 min at a café: UNPLANNED STOP
                .drive(CAFE_MAARIF, PLACE_MOHAMMED_V, -105, -85, 1, false)
                .stay(PLACE_MOHAMMED_V, -85, -10)                 // mission 2
                .drive(PLACE_MOHAMMED_V, CASA_PORT, -10, 0, 0.6, true);   // on his way to mission 3 (late)
        Position aliLast = addDay(ali, aliDay.points(), 96, 58);

        // Malak: arrived at the Marché Central 15 min ago, then paused her sharing → "En pause"
        DemoDay malakDay = new DemoDay()
                .stay(MALAK_START, -45, -35)
                .drive(MALAK_START, MARCHE_CENTRAL, -35, -15, 1, false)
                .stay(MARCHE_CENTRAL, -15, -2);
        addDay(malak, malakDay.points(), 71, 23);
        malak.setSharingEnabled(false);

        // Nora: stopped sending 3 hours ago, on her way to her mission → "Position ancienne" + low battery
        nora.setSharingEnabled(true);
        DemoDay noraDay = new DemoDay()
                .stay(OFFICE, -215, -200)
                .drive(OFFICE, MAARIF, -200, -180, 0.55, true);
        addDay(nora, noraDay.points(), 34, 12);

        return aliLast;
    }

    /** Adds a day of points {minutes, lat, lng, speed}; the battery goes down from batteryStart to batteryEnd (%). */
    private Position addDay(User user, List<double[]> day, int batteryStart, int batteryEnd) {
        Instant now = Instant.now();
        Position last = null;
        for (int i = 0; i < day.size(); i++) {
            double[] p = day.get(i);
            Instant when = now.plusSeconds(Math.round(p[0] * 60));
            int battery = day.size() == 1 ? batteryEnd
                    : batteryStart - (batteryStart - batteryEnd) * i / (day.size() - 1);
            last = newPosition(user, p[1], p[2], (float) p[3], when);
            last.setBattery(battery);
        }
        return last;
    }

    private void clearTodayDemoPositions(User... users) {
        Instant from = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant();
        Instant to = Instant.now().plus(Duration.ofHours(1));
        for (User user : users) {
            List<Position> old = positionRepository
                    .findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(user.getId(), from, to)
                    .stream()
                    .filter(DemoDataLoader::isDemoPoint)
                    .filter(p -> !locationRequestRepository.existsByPositionId(p.getId()))
                    .toList();
            positionRepository.deleteAll(old);
        }
        positionRepository.flush();
    }

    private static boolean isDemoPoint(Position p) {
        return p.getAccuracy() != null && p.getBearing() != null
                && Float.compare(p.getAccuracy(), DEMO_ACCURACY) == 0
                && Float.compare(p.getBearing(), DEMO_BEARING) == 0;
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
        p.setAccuracy(DEMO_ACCURACY);
        p.setSpeed(speed);
        p.setBearing(DEMO_BEARING);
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