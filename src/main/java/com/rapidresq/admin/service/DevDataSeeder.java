package com.rapidresq.admin.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.rapidresq.admin.entity.Role;
import com.rapidresq.admin.entity.User;
import com.rapidresq.admin.repository.UserRepository;
import com.rapidresq.citizen.dto.PriorityInput;
import com.rapidresq.citizen.entity.Incident;
import com.rapidresq.citizen.entity.IncidentCategory;
import com.rapidresq.citizen.entity.IncidentStatus;
import com.rapidresq.citizen.entity.Severity;
import com.rapidresq.citizen.entity.Urgency;
import com.rapidresq.citizen.repository.IncidentRepository;
import com.rapidresq.citizen.service.priority.PriorityEngine;
import com.rapidresq.common.config.AppProperties;
import com.rapidresq.common.event.IncidentReportedEvent;
import com.rapidresq.operator.entity.IncidentNote;
import com.rapidresq.operator.entity.NoteType;
import com.rapidresq.operator.repository.IncidentNoteRepository;
import com.rapidresq.operator.service.IncidentLifecycleService;
import com.rapidresq.rescueteam.entity.Assignment;
import com.rapidresq.rescueteam.entity.RescueTeam;
import com.rapidresq.rescueteam.entity.TeamAvailability;
import com.rapidresq.rescueteam.entity.TeamType;
import com.rapidresq.rescueteam.repository.AssignmentRepository;
import com.rapidresq.rescueteam.repository.RescueTeamRepository;

@Component
@Profile("dev")
@ConditionalOnProperty(prefix = "app.seed", name = "enabled", havingValue = "true")
public class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    public static final String ADMIN_PASSWORD = "Admin@12345";
    public static final String OPERATOR_PASSWORD = "Operator@12345";
    public static final String CITIZEN_PASSWORD = "Citizen@12345";
    public static final String RESCUE_PASSWORD = "Rescue@12345";

    private final AppProperties properties;
    private final Environment environment;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final UserRepository userRepository;
    private final RescueTeamRepository teamRepository;
    private final IncidentRepository incidentRepository;
    private final IncidentNoteRepository noteRepository;
    private final AssignmentRepository assignmentRepository;
    private final IncidentLifecycleService lifecycle;
    private final PriorityEngine priorityEngine;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DevDataSeeder(AppProperties properties, Environment environment, JdbcTemplate jdbcTemplate,
                         TransactionTemplate transactionTemplate, UserRepository userRepository,
                         RescueTeamRepository teamRepository, IncidentRepository incidentRepository,
                         IncidentNoteRepository noteRepository, AssignmentRepository assignmentRepository,
                         IncidentLifecycleService lifecycle, PriorityEngine priorityEngine, PasswordEncoder passwordEncoder,
                         ApplicationEventPublisher events, Clock clock) {
        this.properties = properties;
        this.environment = environment;
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.incidentRepository = incidentRepository;
        this.noteRepository = noteRepository;
        this.assignmentRepository = assignmentRepository;
        this.lifecycle = lifecycle;
        this.priorityEngine = priorityEngine;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            log.error("Demo data seeding is disabled when the 'prod' profile is active");
            return;
        }
        if (properties.seed().reset()) {
            log.warn("SEED_RESET=true: truncating all RAPIDRESQ tables in the development database");
            jdbcTemplate.execute("TRUNCATE TABLE notifications, audit_logs, incident_notes, incident_status_history, "
                    + "assignments, incidents, users, rescue_teams RESTART IDENTITY CASCADE");
        }
        if (userRepository.count() > 0) {
            log.info("Database already contains users; demo data seeding skipped");
            return;
        }
        transactionTemplate.executeWithoutResult(status -> seed());
        log.info("Demo data seeded (development only). See README for demo accounts.");
    }

    private void seed() {
        Instant now = clock.instant();

        RescueTeam fire = team("Fire Unit Alpha", TeamType.FIRE_RESCUE, "Structural and wildland fire response",
                "Central Fire Station, Sector 4", "+1 555 0101", TeamAvailability.AVAILABLE);
        RescueTeam medic1 = team("Medical Response 1", TeamType.MEDICAL, "Advanced life support ambulance crew",
                "City General Hospital, Bay 2", "+1 555 0102", TeamAvailability.AVAILABLE);
        RescueTeam sar = team("Search & Rescue Bravo", TeamType.SEARCH_AND_RESCUE,
                "Technical rescue, confined spaces and collapsed structures", "North Depot", "+1 555 0103",
                TeamAvailability.AVAILABLE);
        RescueTeam highway = team("Highway Response 7", TeamType.ROAD_RESPONSE,
                "Vehicle extrication and traffic incident management", "Ring Road Station", "+1 555 0104",
                TeamAvailability.AVAILABLE);
        RescueTeam disaster = team("Disaster Relief Delta", TeamType.DISASTER_RESPONSE,
                "Flood, storm and large-scale relief operations", "Riverside Logistics Hub", "+1 555 0105",
                TeamAvailability.AVAILABLE);
        team("Medical Response 2", TeamType.MEDICAL, "Basic life support crew (night shift)",
                "Eastside Clinic", "+1 555 0106", TeamAvailability.OFF_DUTY);

        user("System Administrator", "admin@rapidresq.local", ADMIN_PASSWORD, Role.ADMIN, null);
        User op = user("Dispatch Operator A", "operator@rapidresq.local", OPERATOR_PASSWORD, Role.OPERATOR, null);
        User op2 = user("Dispatch Operator B", "operator2@rapidresq.local", OPERATOR_PASSWORD, Role.OPERATOR, null);
        User citizen = user("Demo Citizen", "citizen@rapidresq.local", CITIZEN_PASSWORD, Role.CITIZEN, null);
        User citizen2 = user("Second Demo Citizen", "citizen2@rapidresq.local", CITIZEN_PASSWORD, Role.CITIZEN, null);
        User fireLead = user("Fire Unit Alpha Crew", "fire.team@rapidresq.local", RESCUE_PASSWORD, Role.RESCUE_TEAM, fire);
        User medicLead = user("Medical Response 1 Crew", "medic.team@rapidresq.local", RESCUE_PASSWORD, Role.RESCUE_TEAM, medic1);
        User sarLead = user("Search & Rescue Bravo Crew", "sar.team@rapidresq.local", RESCUE_PASSWORD, Role.RESCUE_TEAM, sar);
        User highwayLead = user("Highway Response 7 Crew", "highway.team@rapidresq.local", RESCUE_PASSWORD, Role.RESCUE_TEAM, highway);
        User disasterLead = user("Disaster Relief Delta Crew", "disaster.team@rapidresq.local", RESCUE_PASSWORD, Role.RESCUE_TEAM, disaster);

        // --- Resolved history -------------------------------------------------------------------------
        Incident binFire = report(citizen, IncidentCategory.FIRE, "Small bin fire behind shopping arcade",
                "A waste bin is burning behind the arcade. Smoke is drifting towards the car park.",
                "Arcade Lane service road", 23.8103, 90.4125, Severity.LOW, Urgency.MEDIUM, 0, ago(now, 9, 0));
        resolveFlow(binFire, op, fire, fireLead, ago(now, 9, 0),
                "Fire extinguished with a single hose line. No damage to surrounding property.");

        Incident truck = report(citizen2, IncidentCategory.ROAD_ACCIDENT, "Truck overturned on highway exit",
                "A delivery truck has overturned on the exit ramp. The driver appears trapped in the cab.",
                "Highway 3, Exit 12 ramp", 23.7801, 90.4250, Severity.HIGH, Urgency.IMMEDIATE, 1, ago(now, 7, 2));
        verify(truck, op, ago(now, 7, 2).plusSeconds(240));
        Assignment first = dispatch(truck, highway, op, ago(now, 7, 2).plusSeconds(360));
        first.release("Reassigned: heavy extrication equipment required", ago(now, 7, 2).plusSeconds(900));
        highway.setAvailability(TeamAvailability.AVAILABLE);
        assignmentRepository.flush();
        Assignment second = dispatch(truck, sar, op, ago(now, 7, 2).plusSeconds(920));
        note(truck, op, NoteType.OPERATIONAL, "Highway Response 7 lacks hydraulic cutters on this shift; reassigned.",
                ago(now, 7, 2).plusSeconds(930));
        completeFlow(truck, second, sar, sarLead, ago(now, 7, 2).plusSeconds(1000),
                "Driver extricated and handed to medical services. Ramp cleared after 2 hours.");

        Incident grass = report(citizen, IncidentCategory.FIRE, "Grass fire beside railway line",
                "Dry grass is burning along roughly 50 metres of the railway embankment.",
                "Railway embankment near Station Road", 23.7925, 90.4078, Severity.MODERATE, Urgency.HIGH, 0,
                ago(now, 5, 4));
        resolveFlow(grass, op2, fire, fireLead, ago(now, 5, 4), "Fire contained and extinguished. Rail operator informed.");

        Incident allergy = report(citizen2, IncidentCategory.MEDICAL_EMERGENCY, "Severe allergic reaction at restaurant",
                "A customer has swelling of the face and difficulty breathing after eating.",
                "Lakeview Restaurant, 14 Lake Road", 23.7949, 90.4043, Severity.HIGH, Urgency.IMMEDIATE, 1,
                ago(now, 3, 6));
        resolveFlow(allergy, op, medic1, medicLead, ago(now, 3, 6),
                "Patient treated on scene with epinephrine and transported in stable condition.");

        Incident bike = report(citizen, IncidentCategory.ROAD_ACCIDENT, "Motorbike skid, rider injured",
                "A motorbike skidded on wet road. The rider is conscious but has a leg injury.",
                "Ring Road near Gate 5", 23.8001, 90.4189, Severity.MODERATE, Urgency.HIGH, 1, ago(now, 2, 3));
        resolveFlow(bike, op2, highway, highwayLead, ago(now, 2, 3),
                "Rider stabilised and transported. Debris cleared from the carriageway.");

        // --- Closed without response ------------------------------------------------------------------
        Incident duplicate = report(citizen2, IncidentCategory.OTHER, "Smoke seen from same apartment block",
                "I can see smoke coming from the apartment block on Green Street.",
                "Green Street apartment block", null, null, Severity.MODERATE, Urgency.MEDIUM, null,
                ago(now, 0, 1).minusSeconds(600));
        Incident faint = report(citizen, IncidentCategory.MEDICAL_EMERGENCY, "Person feeling faint at gym",
                "A gym member is dizzy and sitting down, seems pale.", "FitZone Gym, 3rd floor", null, null,
                Severity.LOW, Urgency.MEDIUM, 1, ago(now, 1, 5));
        lifecycle.transitionAt(faint, IncidentStatus.CANCELLED, op, "Caller confirmed the person recovered after resting",
                ago(now, 1, 5).plusSeconds(420));

        // --- Active operations ------------------------------------------------------------------------
        Incident kitchen = report(citizen, IncidentCategory.FIRE, "Kitchen fire in apartment block",
                "Flames visible from a third-floor kitchen window. Residents are evacuating; some may still be inside.",
                "Green Street apartment block, Flat 3B", 23.8069, 90.4152, Severity.CRITICAL, Urgency.IMMEDIATE, 6,
                ago(now, 0, 1));
        verify(kitchen, op, ago(now, 0, 1).plusSeconds(120));
        Assignment kitchenAssignment = dispatch(kitchen, fire, op, ago(now, 0, 1).plusSeconds(180));
        kitchenAssignment.acknowledge(ago(now, 0, 1).plusSeconds(240));
        kitchenAssignment.start(ago(now, 0, 1).plusSeconds(600));
        lifecycle.transitionAt(kitchen, IncidentStatus.IN_PROGRESS, fireLead, "Fire Unit Alpha started the response",
                ago(now, 0, 1).plusSeconds(600));
        note(kitchen, fireLead, NoteType.PROGRESS_UPDATE, "On scene. Two crews entering; evacuation of floors 3-5 under way.",
                ago(now, 0, 1).plusSeconds(900));
        lifecycle.transitionAt(duplicate, IncidentStatus.REJECTED, op, "Duplicate of " + kitchen.getReference(),
                ago(now, 0, 1).plusSeconds(300));

        Incident collapse = report(citizen2, IncidentCategory.MEDICAL_EMERGENCY, "Elderly man collapsed at bus stop",
                "An elderly man collapsed and is not responding properly. Bystanders are with him.",
                "Bus stop opposite City Library", 23.7330, 90.3925, Severity.HIGH, Urgency.IMMEDIATE, 1,
                now.minusSeconds(1500));
        verify(collapse, op2, now.minusSeconds(1380));
        dispatch(collapse, medic1, op2, now.minusSeconds(1300));

        Incident tree = report(citizen, IncidentCategory.NATURAL_DISASTER, "Fallen tree blocking road after storm",
                "A large tree has fallen across both lanes and brought down a power line.",
                "Old Mill Road", 23.7650, 90.3790, Severity.HIGH, Urgency.HIGH, 4, ago(now, 0, 3));
        verify(tree, op, ago(now, 0, 3).plusSeconds(300));
        Assignment treeAssignment = dispatch(tree, disaster, op, ago(now, 0, 3).plusSeconds(500));
        treeAssignment.acknowledge(ago(now, 0, 3).plusSeconds(800));

        Incident crash = report(citizen2, IncidentCategory.ROAD_ACCIDENT, "Two-car collision on ring road",
                "Two cars collided at the junction. Three occupants, one complaining of neck pain.",
                "Ring Road / Market Street junction", 23.7712, 90.4011, Severity.HIGH, Urgency.HIGH, 3,
                now.minusSeconds(2400));
        verify(crash, op, now.minusSeconds(2100));

        report(citizen, IncidentCategory.NATURAL_DISASTER, "Flash flooding in low-lying street",
                "Water is rising quickly; several ground-floor homes are flooding and some residents are elderly.",
                "Canal Street, Lowtown", 23.7500, 90.3880, Severity.HIGH, Urgency.HIGH, 25, now.minusSeconds(900));
        report(citizen2, IncidentCategory.OTHER, "Strong gas smell near school entrance",
                "A strong smell of gas near the main gate of the primary school.", "Sunrise Primary School, Main Gate",
                null, null, Severity.MODERATE, Urgency.HIGH, null, now.minusSeconds(420));
    }

    private void resolveFlow(Incident incident, User operator, RescueTeam team, User member, Instant reportedAt,
                             String resolution) {
        verify(incident, operator, reportedAt.plusSeconds(180));
        Assignment assignment = dispatch(incident, team, operator, reportedAt.plusSeconds(300));
        completeFlow(incident, assignment, team, member, reportedAt.plusSeconds(360), resolution);
    }

    private void completeFlow(Incident incident, Assignment assignment, RescueTeam team, User member, Instant start,
                              String resolution) {
        assignment.acknowledge(start);
        assignment.start(start.plusSeconds(300));
        lifecycle.transitionAt(incident, IncidentStatus.IN_PROGRESS, member, team.getName() + " started the response",
                start.plusSeconds(300));
        note(incident, member, NoteType.PROGRESS_UPDATE, "On scene and assessing the situation.", start.plusSeconds(900));
        Instant done = start.plus(Duration.ofMinutes(55));
        assignment.complete(done);
        incident.setResolutionNotes(resolution);
        note(incident, member, NoteType.RESOLUTION, resolution, done);
        lifecycle.transitionAt(incident, IncidentStatus.RESOLVED, member, "Resolved by " + team.getName(), done);
        team.setAvailability(TeamAvailability.AVAILABLE);
        // Flush so the partial unique index sees this assignment as completed before the next dispatch.
        assignmentRepository.flush();
    }

    private void verify(Incident incident, User operator, Instant at) {
        lifecycle.transitionAt(incident, IncidentStatus.VERIFIED, operator, "Verified by operator call-back", at);
    }

    private Assignment dispatch(Incident incident, RescueTeam team, User operator, Instant at) {
        Assignment assignment = assignmentRepository.save(new Assignment(incident, team, operator,
                "Proceed with caution; report on arrival.", at));
        team.setAvailability(TeamAvailability.DISPATCHED);
        incident.setAssignedTeam(team);
        lifecycle.transitionAt(incident, IncidentStatus.ASSIGNED, operator, "Dispatched " + team.getName(), at);
        return assignment;
    }

    private Incident report(User reporter, IncidentCategory category, String title, String description, String address,
                            Double lat, Double lng, Severity severity, Urgency urgency, Integer people, Instant at) {
        Incident incident = new Incident(category, title, description, address, lat, lng, severity, urgency, people,
                reporter);
        incident.applyAssessment(priorityEngine.assess(new PriorityInput(category, severity, urgency, people)));
        incident.setCreatedAt(at);
        incidentRepository.save(incident);
        lifecycle.recordCreation(incident, reporter, at);
        events.publishEvent(new IncidentReportedEvent(incident.getId(), reporter.getId()));
        return incident;
    }

    private void note(Incident incident, User author, NoteType type, String content, Instant at) {
        IncidentNote note = new IncidentNote(incident, author, type, content);
        note.setCreatedAt(at);
        noteRepository.save(note);
    }

    private RescueTeam team(String name, TeamType type, String description, String base, String phone,
                            TeamAvailability availability) {
        RescueTeam team = new RescueTeam(name, type);
        team.setDescription(description);
        team.setBaseLocation(base);
        team.setContactName(name + " Duty Officer");
        team.setContactPhone(phone);
        team.setAvailability(availability);
        return teamRepository.save(team);
    }

    private User user(String name, String email, String password, Role role, RescueTeam team) {
        User user = new User(name, email, passwordEncoder.encode(password), "+1 555 0199", role);
        user.setTeam(team);
        return userRepository.save(user);
    }

    private static Instant ago(Instant now, int days, int hours) {
        return now.minus(Duration.ofDays(days)).minus(Duration.ofHours(hours));
    }
}
