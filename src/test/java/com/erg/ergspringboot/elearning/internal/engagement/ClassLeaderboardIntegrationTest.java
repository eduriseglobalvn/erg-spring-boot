package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.PetRosterEggResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardEntryResponse;
import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.ClassLeaderboardResponse;
import com.erg.ergspringboot.elearning.internal.engagement.ClassLeaderboardService.Manager;
import com.erg.ergspringboot.exception.ForbiddenException;
import com.erg.ergspringboot.lms.persistence.Assignment;
import com.erg.ergspringboot.lms.persistence.Attempt;
import com.erg.ergspringboot.lms.persistence.ClassLeaderboardRepository;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentEnrollment;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** "Thi đua" board (V138, V139): XP ranking, grade scope, hiding oneself, own-class scope, per-class switch. */
@ActiveProfiles("test")
@SpringBootTest
@Transactional
class ClassLeaderboardIntegrationTest {

    private static final String TENANT = "tenant-lb";
    private static final String CLASS_A = "class-lb-a";
    private static final String CLASS_B = "class-lb-b";
    private static final String TEACHER = "usr-lb-teacher";
    private static final String OTHER_TEACHER = "usr-lb-other-teacher";
    private static final OffsetDateTime NOW = OffsetDateTime.now();

    @Autowired
    private ClassLeaderboardService service;

    @Autowired
    private ClassLeaderboardRepository repository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private StudentPetService pets;

    @Autowired
    private PetRosterService petRoster;

    @BeforeEach
    void seed() {
        service.clearBoardCache(); // the 45-second board cache outlives each test's rolled-back transaction
        EducationUnit school = new EducationUnit();
        school.setId("school-lb"); school.setTenantId(TENANT); school.setName("Leaderboard School"); school.setType("school");
        entityManager.persist(school);
        user(TEACHER);
        user(OTHER_TEACHER);
        classroom(CLASS_A, TEACHER);
        classroom(CLASS_B, OTHER_TEACHER);
        assignment("a1", CLASS_A);
        assignment("a2", CLASS_A);
        assignment("a3", CLASS_A);
        assignment("b1", CLASS_B);
        OffsetDateTime lastWeek = LeaderboardXp.window(LeaderboardXp.Period.WEEK, ZonedDateTime.now(LeaderboardXp.ZONE))
                .previous(LeaderboardXp.Period.WEEK).start().plusHours(1).toOffsetDateTime();

        student("s-an", "An", CLASS_A);
        attempt("s-an", "a1", "submitted", 10, false, NOW.minusMinutes(5)); // 25 + 10 before the deadline
        attempt("s-an", "a1", "submitted", 10, false, NOW.minusMinutes(4)); // a retake earns nothing
        attempt("s-an", "a2", "submitted", 20, false, NOW.minusMinutes(3)); // 40 + 10
        student("s-binh", "Bình", CLASS_A);
        attempt("s-binh", "a1", "submitted", 10, true, NOW.minusMinutes(3)); // late: 25
        student("s-cuong", "Cường", CLASS_A);
        attempt("s-cuong", "a1", "submitted", null, false, NOW.minusMinutes(3)); // 10 + 10
        attempt("s-cuong", "a2", "in_progress", 20, false, null); // not handed in
        attempt("s-cuong", "a3", "submitted", 20, false, lastWeek); // last week's leader
        student("s-dung", "Dũng", CLASS_A);
        attempt("s-dung", "a1", "submitted", 10, false, NOW.minusMinutes(1), 0); // handed in blank: no XP
        // Primary class B, enrolled in A: listed in both; XP belongs to the student, from every class.
        student("s-em", "Em", CLASS_B);
        enrollment("s-em", CLASS_A);
        attempt("s-em", "a2", "submitted", 10, false, NOW.minusMinutes(2));
        attempt("s-em", "b1", "submitted", 10, false, NOW.minusMinutes(2));
        student("s-other", "Giang", CLASS_B);
        // The board reads XP from the rank ledger (StudentRankService writes it from the hand-ins above).
        xp("s-an", "a1", 35, NOW.minusMinutes(5));
        xp("s-an", "a2", 50, NOW.minusMinutes(3));
        xp("s-binh", "a1", 25, NOW.minusMinutes(3));
        xp("s-cuong", "a1", 20, NOW.minusMinutes(3));
        xp("s-cuong", "a3", 50, lastWeek);
        xp("s-em", "a2", 35, NOW.minusMinutes(2));
        xp("s-em", "b1", 35, NOW.minusMinutes(2));
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void ranksByXpWithoutScoresAndUnrankedLast() {
        ClassLeaderboardResponse board = service.forStudent(TENANT, "usr-s-an", null, null, null);

        assertThat(board.classId()).isEqualTo(CLASS_A);
        assertThat(board.enabled()).isTrue();
        assertThat(board.period()).isEqualTo("WEEK");
        assertThat(board.scope()).isEqualTo("CLASS");
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::studentName)
                .containsExactly("An", "Em", "Bình", "Cường", "Dũng");
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::xp).containsExactly(85, 70, 25, 20, 0);
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::rank).containsExactly(1, 2, 3, 4, null);
        // No PET row yet (nothing ran the PET ledger): the board no longer counts calendar days of its own (#279).
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::streakDays).containsOnly(0);
        // Cường led last week alone and is 4th now; nobody else was ranked last week.
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::rankChange)
                .containsExactly(null, null, null, -3, null);
        assertThat(board.entries()).extracting(ClassLeaderboardEntryResponse::isViewer)
                .containsExactly(true, false, false, false, false);
    }

    @Test
    void theBoardShowsThePetStreakOfEachStudent() {
        // #279: the podium said 12 days where the sidebar (the PET) said 2. Both now read StudentPetService.streaks.
        java.util.Map<String, Integer> pet = new java.util.HashMap<>();
        for (String id : List.of("s-an", "s-binh", "s-cuong", "s-dung", "s-em")) pet.put(id, pets.myPet(TENANT, "usr-" + id).streak());
        service.clearBoardCache();

        ClassLeaderboardResponse board = service.forStudent(TENANT, "usr-s-an", null, null, null);

        assertThat(pet.get("s-an")).isEqualTo(1);
        assertThat(board.entries()).hasSize(5).allSatisfy(entry -> assertThat(entry.streakDays()).isEqualTo(pet.get(entry.studentId())));
    }

    @Test
    void aMissedDueDayBreaksTheStreakAndADayOffDoesNot() {
        LocalDate today = LocalDate.now(LeaderboardXp.ZONE);
        // a3 (class A) fell due yesterday: Cường handed it in last week, An and Bình never did; class B had nothing due.
        entityManager.createNativeQuery("update lms_assignments set due_at = :due, created_at = :created where id = 'a3'")
                .setParameter("due", today.minusDays(1).atTime(12, 0).atZone(LeaderboardXp.ZONE).toOffsetDateTime())
                .setParameter("created", NOW.minusDays(5)).executeUpdate();
        for (String id : List.of("s-an", "s-cuong", "s-other", "s-binh")) {
            entityManager.createNativeQuery("insert into student_pet (tenant_id, student_id, streak, streak_day) values (:t, :s, 4, :day)")
                    .setParameter("t", TENANT).setParameter("s", id)
                    .setParameter("day", id.equals("s-binh") ? today.minusDays(1) : today.minusDays(3)).executeUpdate();
        }

        // An skipped the due day; Giang (class B) had three free days; Bình's last streak day is the due day itself; Dũng has no PET.
        assertThat(pets.streaks(TENANT, List.of("s-an", "s-cuong", "s-other", "s-binh", "s-dung"))).containsOnly(
                java.util.Map.entry("s-cuong", 4), java.util.Map.entry("s-other", 4), java.util.Map.entry("s-binh", 4));
    }

    @Test
    void viewerOnlyReturnsJustTheViewerRowWithRankComputedAgainstTheWholeBoard() {
        ClassLeaderboardResponse board = service.forStudent(TENANT, "usr-s-binh", null, null, null, true);

        assertThat(board.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.studentName()).isEqualTo("Bình");
            assertThat(entry.rank()).isEqualTo(3);
        });
        assertThat(board.me().rank()).isEqualTo(3);
        assertThat(board.me().size()).isEqualTo(5);
        // A blank hand-in (Dũng, zero answers) earns no XP, so he stays unranked.
        assertThat(service.forStudent(TENANT, "usr-s-dung", null, null, null).entries())
                .filteredOn(ClassLeaderboardEntryResponse::isViewer).extracting(ClassLeaderboardEntryResponse::xp).containsExactly(0);
    }

    @Test
    void gradeBoardListsEveryClassOfTheGrade() {
        ClassLeaderboardResponse grade = service.forStudent(TENANT, "usr-s-an", null, "week", "grade");
        assertThat(grade.scope()).isEqualTo("GRADE");
        assertThat(grade.entries()).extracting(ClassLeaderboardEntryResponse::studentName)
                .containsExactly("An", "Em", "Bình", "Cường", "Dũng", "Giang");
    }

    @Test
    void aHiddenStudentKeepsTheirOwnRankButClassmatesAndNotTeachersLoseThem() {
        service.setHidden(TENANT, "usr-s-binh", true);

        ClassLeaderboardResponse own = service.forStudent(TENANT, "usr-s-binh", null, null, null);
        assertThat(own.viewerHidden()).isTrue();
        assertThat(own.entries()).filteredOn(ClassLeaderboardEntryResponse::isViewer)
                .extracting(ClassLeaderboardEntryResponse::rank).containsExactly(3);
        assertThat(service.forStudent(TENANT, "usr-s-an", null, null, null).entries())
                .extracting(ClassLeaderboardEntryResponse::studentName).doesNotContain("Bình");
        assertThat(service.forManager(new Manager(TENANT, TEACHER, false), CLASS_A, null).entries())
                .extracting(ClassLeaderboardEntryResponse::studentName).contains("Bình");
    }

    @Test
    void studentOnlyOpensOwnClasses() {
        assertThatThrownBy(() -> service.forStudent(TENANT, "usr-s-an", CLASS_B, null, null)).isInstanceOf(ForbiddenException.class);
        ClassLeaderboardResponse enrolled = service.forStudent(TENANT, "usr-s-em", CLASS_A, null, null);
        assertThat(enrolled.entries()).filteredOn(ClassLeaderboardEntryResponse::isViewer)
                .extracting(ClassLeaderboardEntryResponse::studentName).containsExactly("Em");
        assertThat(service.forStudent(TENANT, "usr-s-em", null, null, null).classId()).isEqualTo(CLASS_B);
    }

    @Test
    void switchedOffLeaderboardShowsStudentsNothingButTeachersEverything() {
        Manager teacher = new Manager(TENANT, TEACHER, false);
        assertThat(service.classes(teacher)).singleElement()
                .satisfies(row -> assertThat(row.leaderboardEnabled()).isTrue());
        assertThat(repository.findLeaderboardEnabled(TENANT, CLASS_A)).contains(true);

        service.setEnabled(teacher, CLASS_A, false);
        entityManager.clear();

        assertThat(repository.findLeaderboardEnabled(TENANT, CLASS_A)).contains(false);
        ClassLeaderboardResponse student = service.forStudent(TENANT, "usr-s-an", null, null, null);
        assertThat(student.enabled()).isFalse();
        assertThat(student.entries()).isEmpty();
        ClassLeaderboardResponse forTeacher = service.forManager(teacher, CLASS_A, null);
        assertThat(forTeacher.enabled()).isFalse();
        assertThat(forTeacher.entries()).hasSize(5);

        service.setEnabled(teacher, CLASS_A, true);
        assertThat(service.forStudent(TENANT, "usr-s-an", null, null, null).entries()).hasSize(5);
    }

    @Test
    void teacherOutsideTheClassIsForbiddenAndTenantAdminSeesEveryClass() {
        Manager other = new Manager(TENANT, OTHER_TEACHER, false);
        assertThatThrownBy(() -> service.forManager(other, CLASS_A, null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.setEnabled(other, CLASS_A, false)).isInstanceOf(ForbiddenException.class);
        Manager admin = new Manager(TENANT, "usr-lb-admin", true);
        assertThatThrownBy(() -> service.forManager(admin, "cls-of-another-tenant", null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.setEnabled(admin, "cls-of-another-tenant", false)).isInstanceOf(ForbiddenException.class);
        assertThat(service.classes(admin))
                .extracting(row -> row.id()).containsExactly(CLASS_A, CLASS_B);
        // The admin picker lists every school at once: the school name tells two "4/1" apart.
        assertThat(service.classes(admin)).extracting(row -> row.schoolName()).containsOnly("Leaderboard School");
    }

    @Test
    void petRosterShowsEachStudentsPetsInTheClassesTheManagerMayOpen() {
        for (String[] row : new String[][] {{"s-an", "tho", "2026-12-01T00:00:00Z"}, {"s-an", "rong", "2026-12-02T00:00:00Z"},
                {"s-em", "meo", "2026-12-03T00:00:00Z"}, {"s-other", "cao", "2026-12-04T00:00:00Z"}, {"s-dung", "tho", "2026-12-05T00:00:00Z"}}) {
            entityManager.createNativeQuery("insert into student_pet_species (tenant_id, student_id, species, first_at) values (:t, :s, :k, :at)")
                    .setParameter("t", TENANT).setParameter("s", row[0]).setParameter("k", row[1])
                    .setParameter("at", OffsetDateTime.parse(row[2])).executeUpdate();
        }
        entityManager.createNativeQuery("insert into student_pet (tenant_id, student_id, species) values (:t, 's-an', 'rong')")
                .setParameter("t", TENANT).executeUpdate();
        entityManager.createNativeQuery("update lms_students set preview = true where id = 's-dung'").executeUpdate();
        Manager teacher = new Manager(TENANT, TEACHER, false);

        // Bình still hatches the first egg; An has a bought one under way (erg-system#286).
        entityManager.createNativeQuery("insert into student_pet (tenant_id, student_id, warmth) values (:t, 's-binh', 7)")
                .setParameter("t", TENANT).executeUpdate();
        entityManager.createNativeQuery("update student_pet set hatched_at = now() where tenant_id = :t and student_id = 's-an'")
                .setParameter("t", TENANT).executeUpdate();
        entityManager.createNativeQuery("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, warmth, incubating, species)"
                + " values ('egg-an', :t, 's-an', 'lua', 'B', 30, 12, true, 'tho')").setParameter("t", TENANT).executeUpdate();
        entityManager.createNativeQuery("insert into student_pet_ledger (id, tenant_id, student_id, kind, warmth_delta, at)"
                + " values ('warm-binh', :t, 's-binh', 'PRACTICE', 1, timestamptz '2026-12-06T00:00:00Z')").setParameter("t", TENANT).executeUpdate();

        var members = petRoster.roster(teacher, CLASS_A);
        assertThat(members).extracting(row -> row.name()).containsExactlyInAnyOrder("An", "Bình", "Cường", "Em"); // Dũng is a test student
        assertThat(members).filteredOn(row -> row.studentId().equals("s-an")).singleElement().satisfies(an -> {
            assertThat(an.companion()).isEqualTo("rong");
            assertThat(an.species()).extracting(pet -> pet.species()).containsExactly("tho", "rong");
            assertThat(an.species().getFirst().firstAt()).isEqualTo("2026-12-01T00:00:00Z");
        });
        assertThat(members).filteredOn(row -> row.studentId().equals("s-binh")).singleElement()
                .satisfies(binh -> {
                    assertThat(binh.species()).isEmpty();
                    assertThat(binh.eggs()).containsExactly(new PetRosterEggResponse(null, 7, PetEngine.need(null), true));
                    assertThat(binh.lastWarmAt()).isEqualTo("2026-12-06T00:00:00Z");
                });
        assertThat(members).filteredOn(row -> row.studentId().equals("s-an")).singleElement()
                .satisfies(an -> assertThat(an.eggs()).containsExactly(new PetRosterEggResponse("B", 12, 30, true)));

        assertThatThrownBy(() -> petRoster.roster(teacher, CLASS_B)).isInstanceOf(ForbiddenException.class);
        assertThat(petRoster.roster(teacher, null)).extracting(row -> row.studentId()).containsExactlyInAnyOrder("s-an", "s-em");
        // An admin sees every class; Em is in both, so is listed once for each.
        assertThat(petRoster.roster(new Manager(TENANT, "usr-lb-admin", true), null))
                .extracting(row -> row.studentId() + "@" + row.classId())
                .containsExactlyInAnyOrder("s-an@" + CLASS_A, "s-em@" + CLASS_A, "s-em@" + CLASS_B, "s-other@" + CLASS_B);
    }

    private void user(String id) {
        User user = new User();
        user.setId(id);
        user.setTenantId(TENANT);
        user.setEmail(id + "@example.test");
        user.setFullName(id);
        user.setStatus("active");
        user.setAccountType("student");
        user.setMustChangePassword(false);
        user.setIsProfileCompleted(true);
        user.setRecoveryEmailVerified(false);
        entityManager.persist(user);
    }

    private void classroom(String id, String homeroomTeacher) {
        Classroom classroom = new Classroom();
        classroom.setId(id);
        classroom.setTenantId(TENANT);
        classroom.setSchoolId("school-lb");
        classroom.setName(id);
        classroom.setGrade("10");
        classroom.setAcademicYear("2026");
        classroom.setStatus("active");
        classroom.setHomeroomTeacherId(homeroomTeacher);
        entityManager.persist(classroom);
    }

    private void assignment(String id, String classId) {
        Assignment assignment = new Assignment();
        assignment.setId(id);
        assignment.setTenantId(TENANT);
        assignment.setAcademicClassId(classId);
        assignment.setQuizId("qz_math_g6_base");
        assignment.setSubjectId("sub_math");
        assignment.setDueAt(NOW.plusDays(1));
        assignment.setStatus("active");
        assignment.setAssignedBy(classId.equals(CLASS_A) ? TEACHER : OTHER_TEACHER);
        assignment.setRecipientMode("CLASS");
        entityManager.persist(assignment);
    }

    private void student(String id, String name, String classId) {
        user("usr-" + id);
        Student student = new Student();
        student.setId(id);
        student.setTenantId(TENANT);
        student.setSchoolId("school-lb");
        student.setAcademicClassId(classId);
        student.setStudentCode(id.toUpperCase());
        student.setFullName(name);
        student.setUsername(id);
        student.setAuthUserId("usr-" + id);
        student.setStatus("active");
        entityManager.persist(student);
    }

    private void enrollment(String studentId, String classId) {
        StudentEnrollment enrollment = new StudentEnrollment();
        enrollment.setId("enr-" + studentId + "-" + classId);
        enrollment.setTenantId(TENANT);
        enrollment.setSchoolId("school-lb");
        enrollment.setStudentId(studentId);
        enrollment.setClassId(classId);
        enrollment.setStatus("ENROLLED");
        entityManager.persist(enrollment);
    }

    private void xp(String studentId, String assignmentId, int delta, OffsetDateTime at) {
        entityManager.createNativeQuery("""
                        insert into student_rank_lp_change (id, tenant_id, student_id, season_key, assignment_id, kind, delta, reasons,
                            lp_after, tier_key, division, at)
                        values (:id, :t, :s, 'test', :a, 'SUBMIT', :d, '', 0, 'go', 4, :at)
                        """)
                .setParameter("id", "lp-" + studentId + "-" + assignmentId).setParameter("t", TENANT).setParameter("s", studentId)
                .setParameter("a", assignmentId).setParameter("d", delta).setParameter("at", at).executeUpdate();
    }

    private int attempts;

    private void attempt(String studentId, String assignmentId, String status, Integer questions, boolean late,
                         OffsetDateTime submittedAt) {
        attempt(studentId, assignmentId, status, questions, late, submittedAt, 1);
    }

    private void attempt(String studentId, String assignmentId, String status, Integer questions, boolean late,
                         OffsetDateTime submittedAt, int answered) {
        Attempt attempt = new Attempt();
        attempt.setId("att-lb-" + (++attempts));
        attempt.setTenantId(TENANT);
        attempt.setAssignmentId(assignmentId);
        attempt.setQuizId("qz_math_g6_base");
        attempt.setStudentId(studentId);
        attempt.setStatus(status);
        attempt.setTotalQuestions(questions);
        attempt.setSubmittedCount(answered);
        attempt.setLate(late);
        attempt.setPercent(50.0D);
        attempt.setScore(50.0D);
        attempt.setMaxScore(100.0D);
        attempt.setPassed(true);
        attempt.setStartedAt(NOW.minusHours(1));
        attempt.setSubmittedAt(submittedAt);
        attempt.setUpdatedAt(submittedAt == null ? NOW : submittedAt);
        entityManager.persist(attempt);
    }
}
