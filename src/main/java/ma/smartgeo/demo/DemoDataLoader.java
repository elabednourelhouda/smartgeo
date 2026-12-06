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

    /** Demo-only password for the test accounts (stored hashed with BCrypt). */
    private static final String DEMO_PASSWORD = "demo1234";

    /** Demo positions are recognizable by these exact values (a real phone never sends both). */
    private static final float DEMO_ACCURACY = 8f;
    private static final float DEMO_BEARING = 45f;
    private static final float MOVING = 8.5f;   // m/s ≈ 30 km/h in town

    /**
     * Ali's day, consistent with his demo missions (DemoMissionLoader):
     * office → Twin Center (mission 1) → 30 min at a café (unplanned stop) → Place Mohammed V (mission 2)
     * → on his way to Casa-Port (mission 3).
     * {minutes from now, latitude, longitude, speed}
     */
    private static final double[][] ALI_DAY = {
            {-205, 33.5862, -7.6195, 0},        // office (start of the day)
            {-195, 33.5868, -7.6262, MOVING},
            {-186, 33.5884, -7.6309, MOVING},
            {-178, 33.5893, -7.6326, 0},        // Twin Center: arrived (auto check-in)
            {-165, 33.5894, -7.6328, 0},
            {-150, 33.5892, -7.6325, 0},        // mission 1 done
            {-145, 33.5884, -7.6338, MOVING},   // leaves Twin Center...
            {-140, 33.5869, -7.6352, 0},        // ...café in Maârif: UNPLANNED STOP (30 min)
            {-125, 33.5870, -7.6351, 0},
            {-110, 33.5869, -7.6353, 0},
            {-104, 33.5880, -7.6305, MOVING},   // leaves for mission 2
            {-94, 33.5904, -7.6262, MOVING},
            {-89, 33.5917, -7.6218, MOVING},
            {-85, 33.5928, -7.6191, 0},         // Place Mohammed V: arrived
            {-72, 33.5927, -7.6193, 0},
            {-60, 33.5929, -7.6190, 0},         // mission 2 done
            {-40, 33.5928, -7.6192, 0},
            {-20, 33.5927, -7.6190, 0},
            {-10, 33.5935, -7.6178, MOVING},    // leaves for mission 3 (late)
            {-5, 33.5951, -7.6160, MOVING},
            {0, 33.5966, -7.6146, MOVING}       // now
    };

    /** Malak: arrived at the Marché Central 15 min ago, then paused her sharing. */
    private static final double[][] MALAK_DAY = {
            {-35, 33.5898, -7.6108, MOVING},
            {-25, 33.5928, -7.6139, MOVING},
            {-15, 33.5960, -7.6170, 0},
            {-2, 33.5961, -7.6171, 0}
    };

    /** Nora: stopped sending 3 hours ago, before reaching her missions. */
    private static final double[][] NORA_DAY = {
            {-200, 33.5862, -7.6195, 0},
            {-190, 33.5852, -7.6290, MOVING},
            {-180, 33.5843, -7.6345, MOVING}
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
        // Remove today's demo points from previous starts (real GPS points are kept)
        clearTodayDemoPositions(ali, malak, nora);

        // Ali: whole day consistent with his missions, last point = now → "Partage actif"
        ali.setSharingEnabled(true);
        Position aliLast = addDay(ali, ALI_DAY, 96, 58);

        // Malak: on site, sharing paused → "En pause"
        addDay(malak, MALAK_DAY, 71, 23);
        malak.setSharingEnabled(false);

        // Nora: last position 3 hours ago → "Position ancienne"
        nora.setSharingEnabled(true);
        addDay(nora, NORA_DAY, 34, 12);   // low battery: the dashboard warns the admin

        return aliLast;
    }

    /** Adds a day of points; the battery goes down from batteryStart to batteryEnd (%). */
    private Position addDay(User user, double[][] day, int batteryStart, int batteryEnd) {
        Instant now = Instant.now();
        Position last = null;
        for (int i = 0; i < day.length; i++) {
            double[] p = day[i];
            Instant when = now.plus(Duration.ofMinutes((long) p[0]));
            int battery = day.length == 1 ? batteryEnd
                    : batteryStart - (batteryStart - batteryEnd) * i / (day.length - 1);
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