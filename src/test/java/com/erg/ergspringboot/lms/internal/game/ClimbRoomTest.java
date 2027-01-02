package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lcms.quiz.publish.QuestionKindDescriptor;
import com.erg.ergspringboot.lcms.quiz.publish.QuestionKindRegistry;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** A game that is only a definition file: rounds, progress, groups and the host's choices over the socket logic. */
class ClimbRoomTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
            mock(GameSnapshotStore.class), mock(GameResultWriter.class));
    private final Map<String, Wire> wires = new LinkedHashMap<>();
    private long now = 5_000_000L;
    private Room room;

    private final class Wire implements RealtimeSink {
        final List<JsonNode> received = new ArrayList<>();
        Conn conn;

        @Override
        public void send(String frameJson) {
            received.add(mapper.readTree(frameJson));
        }

        @Override
        public void close() { }

        JsonNode last(String type) {
            return received.reversed().stream().filter(n -> n.path("type").asString("").equals(type)).findFirst()
                    .map(n -> n.path("data")).orElse(null);
        }
    }

    @BeforeEach
    void open() {
        manager.clock = () -> now;
        room = new Room();
        room.id = "climb-1";
        room.tenantId = "t";
        room.gameType = "CLIMB";
        room.hostUserId = "teacher";
        room.durationMinutes = 5;
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        for (int i = 0; i < 40; i++) room.roster.put("s" + i, "Student " + i);
        for (int i = 0; i < 5; i++) {
            Question q = new Question();
            q.id = "q" + i;
            q.kind = "single_choice";
            q.points = BigDecimal.ONE;
            q.answerKey = Map.of("correctChoiceId", "a");
            q.payload = Map.of("id", q.id);
            room.questions.add(q);
        }
        manager.register(room);
        connect("teacher");
    }

    private void connect(String... users) {
        for (String user : users) {
            Wire wire = new Wire();
            wires.put(user, wire);
            wire.conn = manager.connect(wire, room, user);
        }
    }

    private void leave(String user) {
        manager.disconnect(room, wires.get(user).conn);
    }

    private void send(String user, String type, Object data) {
        manager.onMessage(room, wires.get(user).conn, type, mapper.valueToTree(data));
    }

    private void pass(long ms) {
        now += ms;
        manager.locked(room, at -> manager.tick(room, at));
    }

    private void start() {
        send("teacher", "host.start", Map.of());
        pass(3_100);
        assertThat(room.status).isEqualTo(Status.RUNNING);
    }

    private void settings(String mode, int groupSize) {
        send("teacher", "host.settings", Map.of("mode", mode, "groupSize", groupSize, "minutes", 10, "options", Map.of("map", "forest")));
    }

    private void progress(String user, int value) {
        send(user, "progress", Map.of("value", value, "stage", value / 100, "lives", 2, "activity", "climbing"));
    }

    /** Answers the question on screen and moves on. */
    private void answer(String user, boolean right) {
        now += 400;
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private Map<Integer, Long> teamSizes() {
        return room.players.values().stream().collect(Collectors.groupingBy(p -> p.team, Collectors.counting()));
    }

    private String lastError(String user) {
        return wires.get(user).last("error").path("code").asString("");
    }

    @Test
    void aRoundAsksItsQuestionsAndTellsHowManyWereRight() {
        connect("s0");
        start();
        JsonNode state = wires.get("s0").last("room.state");
        assertThat(state.path("screen").asString("")).isEqualTo("PLAYING");
        assertThat(state.path("question").isMissingNode()).isTrue();

        send("s0", "round.request", Map.of("kind", "START"));
        JsonNode first = wires.get("s0").last("question");
        assertThat(first.path("round").path("kind").asString("")).isEqualTo("START");
        assertThat(first.toString()).doesNotContain("correctChoiceId");
        answer("s0", true);
        assertThat(wires.get("s0").last("answer.result").path("round").path("marks")).hasSize(1);

        // The line drops between two questions: the new connection gets the same round back, and asking again is harmless.
        connect("s0");
        assertThat(wires.get("s0").last("room.state").path("round").path("marks")).hasSize(1);
        assertThat(wires.get("s0").last("room.state").path("screen").asString("")).isEqualTo("QUESTION");
        send("s0", "round.request", Map.of("kind", "START"));
        answer("s0", false);
        answer("s0", true);

        JsonNode done = wires.get("s0").last("round");
        assertThat(done.path("open").asBoolean(true)).isFalse();
        assertThat(done.path("no").asInt()).isEqualTo(1);
        assertThat(done.path("marks").toString()).isEqualTo("[true,false,true]");
        assertThat(room.players.get("s0").correct).isEqualTo(2);
        assertThat(room.players.get("s0").stars).isZero();

        send("s0", "round.request", Map.of("kind", "DRAGON"));
        assertThat(lastError("s0")).isEqualTo("BAD_ROUND");
    }

    @Test
    void theLevelOfTheTeacherSetsTheQuestionsOfARound() {
        connect("s0");
        assertThat(room.options.getOrDefault("level", "easy")).isEqualTo("easy");
        send("teacher", "host.settings", Map.of("mode", "SOLO", "minutes", 10, "options", Map.of("map", "forest", "level", "insane")));
        assertThat(lastError("teacher")).isEqualTo("BAD_SETTINGS");
        send("teacher", "host.settings", Map.of("mode", "SOLO", "minutes", 10, "options", Map.of("map", "forest", "level", "hard")));
        start();
        send("s0", "round.request", Map.of("kind", "START"));
        for (int i = 0; i < 6; i++) answer("s0", true);
        assertThat(room.players.get("s0").round.open).isTrue();
        answer("s0", false);
        assertThat(room.players.get("s0").round.open).isFalse();
        assertThat(room.players.get("s0").round.total).isEqualTo(7);

        send("s0", "round.request", Map.of("kind", "PULL"));
        answer("s0", true);
        assertThat(room.players.get("s0").round.total).isEqualTo(1);
        assertThat(room.players.get("s0").round.open).isFalse();
    }

    @Test
    void theQuestionsNeverRunOut() {
        connect("s0");
        start();
        for (int i = 0; i < 12; i++) {
            send("s0", "round.request", Map.of("kind", "QUICK"));
            answer("s0", true);
            answer("s0", i % 3 == 0);
            answer("s0", true);
            assertThat(room.players.get("s0").round.no).isEqualTo(i + 1);
            assertThat(room.players.get("s0").round.open).isFalse();
        }
    }

    @Test
    void theBestHeightIsTheScoreAndCannotJumpAhead() {
        connect("s0", "s1");
        start();
        progress("s0", 24);
        progress("s0", 11);
        assertThat(room.players.get("s0").score).isEqualTo(24);
        assertThat(room.players.get("s0").value).isEqualTo(11);
        // 60 m at once is the most, and after that 10 m a second.
        progress("s1", 5_000);
        assertThat(room.players.get("s1").score).isEqualTo(60);
        now += 1_000;
        progress("s1", 5_000);
        assertThat(room.players.get("s1").score).isEqualTo(70);

        pass(600);
        JsonNode players = wires.get("teacher").last("players").path("players");
        assertThat(players.get(0).path("displayName").asString("")).isEqualTo("Student 1");
        assertThat(players.get(1).path("value").asInt()).isEqualTo(11);
        assertThat(wires.get("s0").last("players")).isNull();
        assertThat(wires.get("s0").last("leaderboard").path("me").path("rank").asInt()).isEqualTo(2);
    }

    @Test
    void pairsAreDrawnAtRandomAndNobodyIsLeftAlone() {
        connect("s0", "s1", "s2", "s3");
        settings("ROPE", 0);
        assertThat(teamSizes()).isEqualTo(Map.of(1, 2L, 2, 2L));
        connect("s4");
        assertThat(teamSizes().values()).containsExactlyInAnyOrder(2L, 3L);
        pass(250);
        assertThat(wires.get("s0").last("teams").path("teams")).hasSize(2);

        // Once the teacher moved somebody, newcomers only fill the smallest group.
        int other = 3 - room.players.get("s0").team;
        send("teacher", "host.move", Map.of("playerId", "s0", "team", other));
        Map<String, Integer> arranged = room.players.values().stream().collect(Collectors.toMap(p -> p.userId, p -> p.team));
        connect("s5");
        arranged.forEach((user, team) -> assertThat(room.players.get(user).team).isEqualTo(team));
        send("teacher", "host.move", Map.of("playerId", "s0", "team", 9));
        assertThat(lastError("teacher")).isEqualTo("BAD_TEAM");
    }

    @Test
    void teamsStayPlayableForEveryClassSize() {
        for (int present = 1; present <= 30; present++) {
            connect("s" + present);
            for (int size : new int[] {3, 4, 5}) {
                settings("TEAM", size);
                assertThat(teamSizes().values()).allSatisfy(n -> assertThat(n).isBetween(room.players.size() > 1 ? 2L : 1L, size + 1L));
            }
        }
    }

    @Test
    void aWrongAnswerKeepsTheKeyToItselfWhenTheTeacherHidesIt() {
        room.rules = new Rules(false, false, true, false, true, "LESSON");
        connect("s0");
        start();
        send("s0", "round.request", Map.of("kind", "START"));
        now += 400;
        send("s0", "answer", Map.of("questionId", "q0", "answer", Map.of("choiceId", "b")));
        assertThat(wires.get("s0").last("answer.result").toString()).doesNotContain("correctChoiceId");
        // Back on the explanation after a reload: the question is there again, still without its key.
        connect("s0");
        JsonNode state = wires.get("s0").last("room.state");
        assertThat(state.path("question").path("question").path("id").asString("")).isEqualTo("q0");
        assertThat(state.toString()).doesNotContain("correctChoiceId");
    }

    @Test
    void teamsHaveTheSizeTheTeacherChose() {
        String[] users = new String[25];
        for (int i = 0; i < 25; i++) users[i] = "s" + i;
        connect(users);
        settings("TEAM", 5);
        assertThat(teamSizes().values()).containsOnly(5L).hasSize(5);
        assertThat(room.options).containsEntry("map", "forest");
        settings("TEAM", 7);
        assertThat(room.groupSize).isEqualTo(4);
        settings("CHESS", 0);
        assertThat(lastError("teacher")).isEqualTo("BAD_SETTINGS");
        send("s0", "host.settings", Map.of("mode", "SOLO"));
        assertThat(lastError("s0")).isEqualTo("HOST_ONLY");

        start();
        // Late or back after the start: straight into the smallest team.
        connect("s30");
        assertThat(room.players.get("s30").team).isPositive();
        settings("SOLO", 0);
        assertThat(lastError("teacher")).isEqualTo("BAD_STATE");
    }

    @Test
    void messagesForTheGroupReachOnlyTheGroup() {
        connect("s0", "s1", "s2", "s3");
        settings("ROPE", 0);
        start();
        int team = room.players.get("s0").team;
        send("s0", "team", Map.of("type", "state", "h", 120));
        for (String user : List.of("s1", "s2", "s3")) {
            JsonNode heard = wires.get(user).last("team");
            if (room.players.get(user).team == team) {
                assertThat(heard.path("from").asString("")).isEqualTo("s0");
                assertThat(heard.path("data").path("h").asInt()).isEqualTo(120);
            } else {
                assertThat(heard).isNull();
            }
        }
        assertThat(wires.get("s0").last("team")).isNull();
        for (int i = 0; i < 200; i++) send("s0", "team", Map.of("i", i));
        long passedOn = wires.values().stream().flatMap(w -> w.received.stream()).filter(n -> n.path("type").asString("").equals("team")).count();
        assertThat(passedOn).isEqualTo(20);

        leave("s0");
        pass(250);
        assertThat(wires.get("s1").last("teams").toString()).contains("\"online\":false");
    }

    @Test
    void theTeacherAddsTimeAndPausingStopsEveryClock() {
        connect("s0");
        start();
        long endsAt = room.endsAt;
        long zero = room.clockZero;
        send("teacher", "host.time", Map.of("minutes", 1));
        assertThat(room.endsAt).isEqualTo(endsAt + 60_000);
        send("teacher", "host.pause", Map.of());
        now += 30_000;
        progress("s0", 20);
        assertThat(room.players.get("s0").score).isZero();
        send("teacher", "host.time", Map.of("minutes", -1));
        send("teacher", "host.resume", Map.of());
        assertThat(room.endsAt).isEqualTo(endsAt + 30_000);
        assertThat(room.clockZero).isEqualTo(zero + 30_000);

        pass(6 * 60_000);
        assertThat(room.status).isEqualTo(Status.ENDED);
        assertThat(wires.get("teacher").last("room.ended").path("final").get(0).has("score")).isTrue();
        assertThat(wires.get("teacher").last("room.ended").path("stats").has("perQuestion")).isTrue();
    }

    @Test
    void theRoomSurvivesARestart() {
        connect("s0", "s1");
        settings("ROPE", 0);
        start();
        send("s0", "round.request", Map.of("kind", "START"));
        answer("s0", true);
        progress("s0", 12);
        Room copy = mapper.readValue(mapper.writeValueAsString(room), Room.class);
        assertThat(copy.mode).isEqualTo("ROPE");
        assertThat(copy.players.get("s0").team).isEqualTo(1);
        assertThat(copy.players.get("s0").score).isEqualTo(12);
        assertThat(copy.players.get("s0").round.marks).containsExactly(true);
    }

    @Test
    void theClimbPlaysEveryKindThatIsGradedAndTheHackOnlyKnownOnes() throws Exception {
        List<String> graded = QuestionKindRegistry.all().stream().filter(QuestionKindDescriptor::autoGradable)
                .map(QuestionKindDescriptor::runtimeKind).toList();
        assertThat(graded).allMatch(GameDefinition.of("CLIMB")::plays);
        assertThat(graded).containsAll(GameDefinition.of("HACK").questionKinds());
        assertThat(GameDefinition.of("HACK").plays("judgement_matrix")).isFalse();
        // The trial server shows one of each, under the names published quizzes use.
        try (var in = getClass().getResourceAsStream("/games/sample-questions.json")) {
            assertThat(mapper.readTree(in).valueStream().map(q -> q.path("kind").asString(""))).containsExactlyInAnyOrderElementsOf(graded);
        }
    }

    @Test
    void theSwingPlaysAloneOrInTeamsWithoutARope() {
        GameDefinition swing = GameDefinition.of("SWING");
        assertThat(swing.progress().perSecond()).isEqualTo(20);
        assertThat(swing.progress().burst()).isEqualTo(100);
        assertThat(swing.modes()).containsOnlyKeys("SOLO", "TEAM");
        assertThat(swing.sizes("TEAM")).containsExactly(4, 3, 5);
    }

    @Test
    void unknownGamesAreNotLoaded() {
        assertThat(GameDefinition.of("CHESS")).isNull();
        assertThat(GameDefinition.of("../application")).isNull();
        assertThat(GameDefinition.of("HACK").rounds()).isNull();
    }
}
