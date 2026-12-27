package com.erg.ergspringboot.lms.internal.game;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.erg.ergspringboot.config.PostgreSqlTestDatabase;
import com.erg.ergspringboot.lcms.persistence.quiz.bank.Quiz;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersion;
import com.erg.ergspringboot.lcms.persistence.quiz.version.QuizVersionQuestion;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.organization.EducationUnit;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

/** Create and join a game room over HTTP: permissions, class membership, filtered kinds and the wrong-code limit. */
@ActiveProfiles("test")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@EnabledIf("postgresAvailable")
class GameRoomHttpIntegrationTest {

    private static final String TENANT = "tenant-games-it";

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        PostgreSqlTestDatabase.register(registry);
    }

    static boolean postgresAvailable() {
        String configured = System.getProperty("erg.test.postgres.url");
        if (configured == null || configured.isBlank()) configured = System.getenv("ERG_TEST_POSTGRES_URL");
        if (configured != null && !configured.isBlank()) return true;
        try { return DockerClientFactory.instance().isDockerAvailable(); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private EntityManager entityManager;
    @Autowired private GameRoomManager manager;
    @Autowired private GameResultWriter writer;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String userId, String permission) {
        return request.header("X-Tenant-ID", TENANT).header("X-User-ID", userId)
                .header("X-Roles", permission.equals("*") ? "system.super_admin" : "tester").header("X-Permissions", permission).contentType("application/json");
    }

    @Test
    void teacherCreatesRoomStudentsOfTheClassJoinOthersAndWrongCodesAreRejected() throws Exception {
        seed();
        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].quizVersionId").value("qv-games"))
                .andExpect(jsonPath("$.data[0].questionCount").value(3))
                .andExpect(jsonPath("$.data[0].playableCount").value(2))
                .andExpect(jsonPath("$.data[0].filteredCount").value(1))
                .andExpect(jsonPath("$.data[0].filteredByKind.essay").value(1));

        // A student has no host permission.
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-a", "lms.games.play")
                        .content(create(10)))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(4)))
                .andExpect(status().isBadRequest());

        String body = mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(10)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOBBY"))
                .andExpect(jsonPath("$.data.gameType").value("HACK"))
                .andExpect(jsonPath("$.data.questionCount").value(2))
                .andExpect(jsonPath("$.data.rules.allowHack").value(true))
                .andExpect(jsonPath("$.data.code", matchesPattern("\\d{4}")))
                .andReturn().getResponse().getContentAsString();
        String code = body.replaceAll(".*\"code\":\"(\\d{4})\".*", "$1");
        String roomId = body.replaceAll(".*\"id\":\"([^\"]+)\",\"gameType\".*", "$1");

        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-a", "lms.games.play")
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(roomId));
        mockMvc.perform(as(get("/api/v1/lms/games/rooms/{id}", roomId), "usr-games-a", "lms.games.play"))
                .andExpect(status().isOk());
        // Without a code: the room open for the student's own class, and nothing for anybody else.
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-a", "lms.games.play").content("{\"code\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(roomId));
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-outsider", "lms.games.play").content("{\"code\":\"\"}"))
                .andExpect(status().isNotFound());
        // Not a student of the room's class.
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-outsider", "lms.games.play")
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/lms/games/rooms/{id}", roomId), "usr-games-outsider", "lms.games.play"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/lms/games/rooms"), "usr-games-teacher", "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + roomId + "')]", hasSize(1)));

        String wrong = code.equals("0000") ? "0001" : "0000";
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-b", "lms.games.play")
                            .content("{\"code\":\"" + wrong + "\"}"))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-b", "lms.games.play")
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void aTeacherOpensATrialMatchThatNobodyElseSees() throws Exception {
        seed();
        String climb = "{\"gameType\":\"CLIMB\"}";
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/practice"), "usr-games-a", "lms.games.play").content(climb))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/practice"), "usr-games-teacher", "lms.games.host").content("{\"gameType\":\"NOPE\"}"))
                .andExpect(status().isBadRequest());
        String body = mockMvc.perform(as(post("/api/v1/lms/games/rooms/practice"), "usr-games-teacher", "lms.games.host").content(climb))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOBBY"))
                .andExpect(jsonPath("$.data.gameType").value("CLIMB"))
                .andExpect(jsonPath("$.data.code").value(""))
                .andReturn().getResponse().getContentAsString();
        String roomId = body.replaceAll(".*\"id\":\"([^\"]+)\",\"gameType\".*", "$1");
        mockMvc.perform(as(get("/api/v1/lms/games/rooms/{id}", roomId), "usr-games-teacher", "lms.games.host"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/lms/games/rooms/{id}", roomId), "usr-games-a", "lms.games.play"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/lms/games/rooms/join"), "usr-games-a", "lms.games.play").content("{\"code\":\"\"}"))
                .andExpect(content().string(not(containsString(roomId))));
        mockMvc.perform(as(get("/api/v1/lms/games/rooms"), "usr-games-teacher", "lms.games.host"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == '" + roomId + "')]", hasSize(0)));
    }

    @Test
    void classWrongRoomsLastGameAndAccuracyComeFromEarlierEndedRooms() throws Exception {
        seed();
        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].classSize").value(2))
                .andExpect(jsonPath("$.data[0].classWrongCount").value(0))
                .andExpect(jsonPath("$.data[0].lastGame").doesNotExist());
        // No wrong answers yet: nothing to play.
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(10, "CLASS_WRONG")))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(10, "NOPE")))
                .andExpect(status().isBadRequest());

        // An earlier ended room: q0 wrong then right, q1 right (2 of 3 correct); a wrong essay-like id is ignored.
        entityManager.createNativeQuery("""
                insert into game_room (id, tenant_id, game_type, join_code, quiz_version_id, class_id, host_user_id,
                    status, duration_minutes, question_count, created_at, ended_at)
                values ('gr-old', :t, 'HACK', '1234', 'qv-games', 'class-games', 'usr-games-teacher', 'ENDED', 10, 2,
                    now() - interval '2 hours', now() - interval '1 hour')
                """).setParameter("t", TENANT).executeUpdate();
        entityManager.createNativeQuery(
                "insert into game_room_quiz (room_id, quiz_version_id, position) values ('gr-old', 'qv-games', 0)").executeUpdate();
        entityManager.createNativeQuery("""
                insert into game_answer (room_id, user_id, question_id, attempt_no, context, correct, answered_ms)
                values ('gr-old', 'usr-games-a', 'q0', 1, 'play', false, 900),
                       ('gr-old', 'usr-games-a', 'q0', 2, 'play', true, 900),
                       ('gr-old', 'usr-games-b', 'q1', 1, 'play', true, 900)
                """).executeUpdate();

        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(jsonPath("$.data[0].classWrongCount").value(1))
                .andExpect(jsonPath("$.data[0].lastGame.roomId").value("gr-old"))
                .andExpect(jsonPath("$.data[0].lastGame.gameType").value("HACK"))
                .andExpect(jsonPath("$.data[0].lastGame.className").value("Games 6A"));
        // Exercise bank asks without a class: lastGame only, class fields null.
        mockMvc.perform(as(get("/api/v1/lms/games/sources"), "usr-games-teacher", "*"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].lastGame.roomId").value("gr-old"))
                .andExpect(jsonPath("$.data[0].classSize").doesNotExist())
                .andExpect(jsonPath("$.data[0].classWrongCount").doesNotExist());
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(10, "CLASS_WRONG")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.questionCount").value(1))
                .andExpect(jsonPath("$.data.questionSet").value("CLASS_WRONG"))
                .andExpect(jsonPath("$.data.quizId").value("qz-games"))
                .andExpect(jsonPath("$.data.quizVersionId").value("qv-games"))
                .andExpect(jsonPath("$.data.accuracy").doesNotExist());
        mockMvc.perform(as(get("/api/v1/lms/games/rooms"), "usr-games-teacher", "*"))
                .andExpect(jsonPath("$.data[?(@.id == 'gr-old')].accuracy", contains(closeTo(2.0 / 3, 0.001))))
                .andExpect(jsonPath("$.data[?(@.id == 'gr-old')].questionSet", contains("ALL")));
    }

    @Test
    void aRoomMixesSeveralQuizzesDropsRepeatsAndTheListFollowsTheClassModule() throws Exception {
        seed();
        secondQuiz();
        String body = mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content("""
                        {"gameType":"HACK","quizVersionIds":["qv-games","qv-games-2"],"classId":"class-games","durationMinutes":10}
                        """))
                .andExpect(status().isOk())
                // q0 q1 from the first; q0 is repeated in the second, its q1 is another question under the same id.
                .andExpect(jsonPath("$.data.questionCount").value(3))
                .andExpect(jsonPath("$.data.quizTitle").value("Games quiz (+1 bài)"))
                .andExpect(jsonPath("$.data.quizIds", contains("qz-games", "qz-games-2")))
                .andReturn().getResponse().getContentAsString();
        GameModel.Room room = manager.get(body.replaceAll(".*\"id\":\"([^\"]+)\",\"gameType\".*", "$1"));
        // A wrong answer on the second quiz's "q1", which the room had to rename.
        GameModel.Player player = new GameModel.Player();
        player.userId = "usr-games-a";
        player.displayName = "HS a";
        String renamed = room.questions.get(2).id;
        org.assertj.core.api.Assertions.assertThat(renamed).isNotEqualTo("q1");
        player.log.add(new GameModel.AnswerRecord(renamed, 1, false, 900));
        room.players.put(player.userId, player);
        room.endedAt = System.currentTimeMillis();
        writer.write(room);
        // It counts for the quiz it came from, not for the other quiz that also has a "q1".
        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(jsonPath("$.data[?(@.quizId == 'qz-games-2')].classWrongCount", contains(1)))
                .andExpect(jsonPath("$.data[?(@.quizId == 'qz-games')].classWrongCount", contains(0)));
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content("""
                        {"gameType":"HACK","quizVersionId":"qv-games-2","classId":"class-games","durationMinutes":10,"questionSet":"CLASS_WRONG"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.questionCount").value(1));
        mockMvc.perform(as(post("/api/v1/lms/games/rooms"), "usr-games-teacher", "*").content(create(10, "CLASS_WRONG")))
                .andExpect(status().isUnprocessableEntity());
        org.assertj.core.api.Assertions.assertThat(writer.history(TENANT, "usr-games-teacher", 10))
                .singleElement().satisfies(row -> {
                    org.assertj.core.api.Assertions.assertThat(row.quizIds()).containsExactly("qz-games", "qz-games-2");
                    org.assertj.core.api.Assertions.assertThat(row.quizTitles()).containsExactlyElementsOf(room.quizTitles).hasSize(2)
                            .startsWith("Games quiz");
                });

        // A kind the room drops must not be counted as playable by the list either.
        sql("update quiz_version_questions set kind = 'judgement_matrix' where quiz_version_id = 'qv-games-2' and runtime_question_id = 'q1' and tenant_id = :t");
        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(jsonPath("$.data[?(@.quizId == 'qz-games-2')].playableCount", contains(1)));

        // The class studies one Module: only that Module's quizzes are offered.
        sql("insert into curriculum_subjects (id, tenant_id, code, name, status, sort_order, created_at, updated_at) values ('sub-g', :t, 'G', 'IC3', 'ACTIVE', 0, now(), now())");
        sql("insert into curriculum_levels (id, tenant_id, subject_id, code, name, status, sort_order, created_at, updated_at) values ('lvl-g', :t, 'sub-g', 'L1', 'Level 1', 'ACTIVE', 0, now(), now())");
        sql("insert into curriculum_class_subject_allocations (id, tenant_id, school_id, academic_year, academic_class_id, subject_id, level_id) values ('al-g', :t, 'school-games', '2026', 'class-games', 'sub-g', 'lvl-g')");
        sql("update lms_quizzes set subject_id = 'sub-g', level_id = 'lvl-g' where id = 'qz-games-2' and tenant_id = :t");
        mockMvc.perform(as(get("/api/v1/lms/games/sources").param("classId", "class-games"), "usr-games-teacher", "*"))
                .andExpect(jsonPath("$.data[*].quizId", contains("qz-games-2")));

        // A room opened before this feature and restored from its snapshot still saves its result.
        room.id = java.util.UUID.randomUUID().toString();
        room.quizVersionIds = new java.util.ArrayList<>();
        room.questions.forEach(q -> { q.sourceId = null; q.quizVersionId = null; });
        writer.write(room);
        org.assertj.core.api.Assertions.assertThat(writer.history(TENANT, "usr-games-teacher", 10))
                .filteredOn(row -> row.id().equals(room.id)).singleElement()
                .satisfies(row -> {
                    org.assertj.core.api.Assertions.assertThat(row.quizIds()).containsExactly("qz-games");
                    org.assertj.core.api.Assertions.assertThat(row.accuracy()).isEqualTo(0.0);
                });
    }

    private void sql(String statement) {
        entityManager.createNativeQuery(statement).setParameter("t", TENANT).executeUpdate();
    }

    private void secondQuiz() {
        Quiz quiz = new Quiz();
        quiz.setId("qz-games-2"); quiz.setTenantId(TENANT); quiz.setTitle("Second quiz"); quiz.setKind("practice");
        quiz.setStatus("published"); quiz.setVersion(1);
        entityManager.persist(quiz);
        QuizVersion version = new QuizVersion();
        version.setId("qv-games-2"); version.setQuizId("qz-games-2"); version.setTenantId(TENANT); version.setVersionLabel("v1");
        version.setVersionNumber(1); version.setRuntimeQuiz(Map.of()); version.setAnswerKey(Map.of());
        version.setGradingMode("server-authoritative"); version.setSchemaVersion(1); version.setContentHash("hash-games-2");
        version.setPublishedAt(OffsetDateTime.now()); version.setIsActive(true);
        entityManager.persist(version);
        entityManager.flush();
        List<String> titles = List.of("Q0", "Another");
        for (int i = 0; i < titles.size(); i++) {
            QuizVersionQuestion q = new QuizVersionQuestion();
            q.setQuizVersionId("qv-games-2"); q.setTenantId(TENANT); q.setRuntimeQuestionId("q" + i);
            q.setKind("single_choice"); q.setPoints(BigDecimal.ONE); q.setAutoGradable(true);
            q.setGradingPolicy("auto"); q.setOrderIndex(i);
            q.setBody(Map.of("id", "q" + i, "title", titles.get(i), "choices", List.of(Map.of("id", "a"), Map.of("id", "b"))));
            q.setAnswerKey(Map.of("correctChoiceId", "a"));
            entityManager.persist(q);
        }
        entityManager.flush();
    }

    private static String create(int minutes) {
        return create(minutes, "ALL");
    }

    private static String create(int minutes, String questionSet) {
        return """
                {"gameType":"HACK","quizVersionId":"qv-games","classId":"class-games","durationMinutes":%d,"questionSet":"%s",
                 "rules":{"allowHack":true,"emergencyPatch":false,"showLeaderboard":true,"showSolution":true,
                          "allowLateJoin":true,"questionOrder":"RANDOM"}}
                """.formatted(minutes, questionSet);
    }

    private void seed() {
        entityManager.createNativeQuery("select set_config('app.tenant_id', :t, true)")
                .setParameter("t", TENANT).getSingleResult();
        EducationUnit school = new EducationUnit();
        school.setId("school-games"); school.setTenantId(TENANT); school.setName("Games School"); school.setType("school");
        entityManager.persist(school);
        for (String userId : List.of("usr-games-a", "usr-games-b", "usr-games-outsider", "usr-games-teacher")) {
            User user = new User();
            user.setId(userId); user.setTenantId(TENANT); user.setUsername(userId); user.setEmail(userId + "@example.test");
            user.setFullName(userId); user.setStatus("ACTIVE"); user.setMustChangePassword(false);
            user.setIsProfileCompleted(true); user.setRecoveryEmailVerified(false);
            entityManager.persist(user);
        }
        Classroom classroom = new Classroom();
        classroom.setId("class-games"); classroom.setTenantId(TENANT); classroom.setSchoolId("school-games");
        classroom.setName("Games 6A"); classroom.setGrade("6"); classroom.setAcademicYear("2026"); classroom.setStatus("active");
        entityManager.persist(classroom);
        for (String suffix : List.of("a", "b")) {
            Student student = new Student();
            student.setId("stu-games-" + suffix); student.setTenantId(TENANT); student.setSchoolId("school-games");
            student.setAcademicClassId("class-games"); student.setStudentCode("G-" + suffix); student.setFullName("HS " + suffix);
            student.setAuthUserId("usr-games-" + suffix); student.setStatus("active");
            entityManager.persist(student);
        }
        Quiz quiz = new Quiz();
        quiz.setId("qz-games"); quiz.setTenantId(TENANT); quiz.setTitle("Games quiz"); quiz.setKind("practice");
        quiz.setStatus("published"); quiz.setVersion(1);
        entityManager.persist(quiz);
        QuizVersion version = new QuizVersion();
        version.setId("qv-games"); version.setQuizId("qz-games"); version.setTenantId(TENANT); version.setVersionLabel("v1");
        version.setVersionNumber(1); version.setRuntimeQuiz(Map.of()); version.setAnswerKey(Map.of());
        version.setGradingMode("server-authoritative"); version.setSchemaVersion(1); version.setContentHash("hash-games");
        version.setPublishedAt(OffsetDateTime.now()); version.setIsActive(true);
        entityManager.persist(version);
        entityManager.flush();
        for (int i = 0; i < 3; i++) {
            boolean essay = i == 2;
            QuizVersionQuestion q = new QuizVersionQuestion();
            q.setQuizVersionId("qv-games"); q.setTenantId(TENANT); q.setRuntimeQuestionId("q" + i);
            q.setKind(essay ? "essay" : "single_choice"); q.setPoints(BigDecimal.ONE); q.setAutoGradable(!essay);
            q.setGradingPolicy(essay ? "manual" : "auto"); q.setOrderIndex(i);
            q.setBody(Map.of("id", "q" + i, "title", "Q" + i, "choices", List.of(Map.of("id", "a"), Map.of("id", "b")),
                    "feedback", Map.of("correct", "Well done", "incorrect", "It was A")));
            q.setAnswerKey(essay ? null : Map.of("correctChoiceId", "a"));
            entityManager.persist(q);
        }
        entityManager.flush();
    }
}
