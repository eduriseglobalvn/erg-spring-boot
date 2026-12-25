package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.DigEngine.Beach;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The DIG game over the room's socket logic: what a dig gives, what a player is told, and what stays on the server. */
class DigEngineTest {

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
        room.id = "dig-1";
        room.tenantId = "t";
        room.gameType = "DIG";
        room.hostUserId = "teacher";
        room.durationMinutes = 10;
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        for (int i = 0; i < 4; i++) room.roster.put("s" + i, "Student " + i);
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
        connect("s0");
        connect("s1");
        send("teacher", "host.start", Map.of());
        now += 3_100;
        manager.locked(room, at -> manager.tick(room, at));
        assertThat(room.status).isEqualTo(Status.RUNNING);
    }

    private void connect(String user) {
        Wire wire = new Wire();
        wires.put(user, wire);
        wire.conn = manager.connect(wire, room, user);
    }

    private void send(String user, String type, Object data) {
        manager.onMessage(room, wires.get(user).conn, type, mapper.valueToTree(data));
    }

    private void dig(String user, int cell) {
        send(user, "dig.open", Map.of("cell", cell));
    }

    private void answer(String user, boolean right) {
        now += 400;
        send(user, "round.request", Map.of("kind", "SPADE"));
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private Beach beach(String user) {
        return room.dig.get(user);
    }

    private JsonNode view(String user) {
        return wires.get(user).last("dig");
    }

    @Test
    void everyPlayerGetsACoveredBeachAndTheHostNone() {
        assertThat(view("s0").path("side").asInt()).isEqualTo(8);
        assertThat(view("s0").path("spades").asInt()).isEqualTo(DigEngine.SPADES);
        assertThat(view("s0").path("cells")).hasSize(64).allMatch(c -> c.asInt() == DigEngine.COVERED);
        assertThat(wires.get("teacher").last("dig")).isNull();
        assertThat(beach("s0").hidden).as("no crab is placed before the first dig").isNull();
    }

    @RepeatedTest(30)
    void theFirstDigIsSafeAndSpreads() {
        int cell = (int) (now % 64) + beach("s0").level * 7;
        dig("s0", cell % 64);
        Beach b = beach("s0");
        assertThat(b.cells[cell % 64]).isZero();
        assertThat(room.players.get("s0").score).isEqualTo((64 - 8 - b.left) * DigEngine.SAFE_POINTS).isGreaterThanOrEqualTo(40);
        assertThat(b.spades).isEqualTo(DigEngine.SPADES - 1);
        now += 137;
    }

    @Test
    void aPlayerIsNeverToldWhereTheCrabsAre() {
        dig("s0", 0);
        Beach b = beach("s0");
        // Every message s0 ever got: no field of the hidden layout, and a covered square says nothing.
        for (JsonNode message : wires.get("s0").received) assertThat(message.toString()).doesNotContain("hidden");
        JsonNode cells = view("s0").path("cells");
        for (int i = 0; i < 64; i++) {
            if (b.hidden[i]) assertThat(cells.get(i).asInt()).isEqualTo(DigEngine.COVERED);
        }
        assertThat(view("s1").path("cells")).allMatch(c -> c.asInt() == DigEngine.COVERED);
    }

    @Test
    void aCrabCostsPointsAndThePlayerDigsOn() {
        dig("s0", 0);
        Beach b = beach("s0");
        Player p = room.players.get("s0");
        int before = p.score;
        int crab = firstHidden(b, true);
        dig("s0", crab);
        assertThat(b.cells[crab]).isEqualTo(DigEngine.CRAB);
        assertThat(p.score).isEqualTo(Math.max(0, before - DigEngine.CRAB_POINTS));
        assertThat(view("s0").path("cells").get(crab).asInt()).isEqualTo(DigEngine.CRAB);
        dig("s0", firstHidden(b, false));
        assertThat(b.spades).isZero();
        assertThat(p.score).isEqualTo(Math.max(0, before - DigEngine.CRAB_POINTS) + DigEngine.SAFE_POINTS);
    }

    @Test
    void withoutSpadesNothingIsDugUntilARightAnswer() {
        dig("s0", 0);
        Beach b = beach("s0");
        b.spades = 0;
        int safe = firstHidden(b, false);
        dig("s0", safe);
        assertThat(b.cells[safe]).isEqualTo(DigEngine.COVERED);
        assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("NO_SPADES");
        answer("s0", false);
        assertThat(b.spades).isZero();
        answer("s0", true);
        assertThat(b.spades).isEqualTo(DigEngine.SPADES);
        assertThat(view("s0").path("spades").asInt()).isEqualTo(DigEngine.SPADES);
        dig("s0", safe);
        assertThat(b.cells[safe]).isBetween(1, 8);
    }

    @Test
    void flagsAreFreeKeptOnTheServerAndStopNoDig() {
        dig("s0", 0);
        Beach b = beach("s0");
        int spades = b.spades;
        int crab = firstHidden(b, true);
        send("s0", "dig.flag", Map.of("cell", crab));
        assertThat(view("s0").path("cells").get(crab).asInt()).isEqualTo(DigEngine.FLAG);
        dig("s0", crab);
        assertThat(b.cells[crab]).as("a flagged square is not dug").isEqualTo(DigEngine.FLAG);
        assertThat(b.spades).isEqualTo(spades);
        send("s0", "dig.flag", Map.of("cell", crab));
        assertThat(b.cells[crab]).isEqualTo(DigEngine.COVERED);
    }

    @Test
    void aClearedBeachPaysABonusAndTheNextOneIsBigger() {
        dig("s0", 0);
        Beach b = beach("s0");
        Player p = room.players.get("s0");
        b.spades = 100;
        for (int i = 0; i < 64; i++) if (!b.hidden[i]) dig("s0", i);
        assertThat(b.left).isZero();
        assertThat(p.score).isEqualTo(56 * DigEngine.SAFE_POINTS + DigEngine.CLEAR_POINTS);
        send("s0", "dig.next", Map.of());
        Beach next = beach("s0");
        assertThat(next.level).isEqualTo(2);
        assertThat(next.side).isEqualTo(10);
        assertThat(next.crabs).isEqualTo(15);
        assertThat(next.spades).isEqualTo(b.spades);
        assertThat(view("s0").path("cells")).hasSize(100).allMatch(c -> c.asInt() == DigEngine.COVERED);
        assertThat(DigEngine.crabs(3)).isEqualTo(24);
        assertThat(DigEngine.crabs(4)).isEqualTo(26);
        assertThat(DigEngine.crabs(40)).isEqualTo(DigEngine.MOST_CRABS);
    }

    @Test
    void theBeachIsStillThereAfterALostConnectionAndStandsStillWhilePaused() {
        dig("s0", 0);
        int left = beach("s0").left;
        manager.disconnect(room, wires.get("s0").conn);
        connect("s0");
        assertThat(view("s0").path("left").asInt()).isEqualTo(left);
        send("teacher", "host.pause", Map.of());
        dig("s0", firstHidden(beach("s0"), false));
        assertThat(beach("s0").left).isEqualTo(left);
    }

    @Test
    void aClientReportingProgressGainsNothing() {
        send("s0", "progress", Map.of("value", 9_999, "stage", 1, "lives", 0, "activity", ""));
        assertThat(room.players.get("s0").score).isZero();
    }

    private static int firstHidden(Beach b, boolean crab) {
        for (int i = 0; i < b.cells.length; i++) if (b.hidden[i] == crab && b.cells[i] == DigEngine.COVERED) return i;
        throw new AssertionError("no such square");
    }
}
