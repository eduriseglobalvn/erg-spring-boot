package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.DigEngine.Field;
import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The DIG game over the room's socket logic: what a step does, what a mine does, what a scan shows, and what stays on the server. */
class DigEngineTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final GameRoomManager manager = new GameRoomManager(new GradingEngine(), new GameBalance(), mapper,
            mock(GameSnapshotStore.class), mock(GameResultWriter.class));
    private final Map<String, Wire> wires = new LinkedHashMap<>();
    private static int rooms;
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
        room.id = "dig-" + rooms++;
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

    private void step(String user, int to) {
        send(user, "dig.step", Map.of("to", to));
    }

    private void answer(String user, boolean right) {
        now += 400;
        send(user, "round.request", Map.of("kind", "SCAN"));
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private void tick() {
        now += 400;
        manager.locked(room, at -> manager.tick(room, at));
    }

    private Field field(String user) {
        return room.dig.get(user);
    }

    private JsonNode view(String user) {
        return wires.get(user).last("dig");
    }

    private String error(String user) {
        JsonNode error = wires.get(user).last("error");
        return error == null ? null : error.path("code").asString();
    }

    /** The squares next to one, side by side. */
    private static List<Integer> beside(Field f, int cell) {
        List<Integer> next = new ArrayList<>();
        if (cell % f.cols > 0) next.add(cell - 1);
        if (cell % f.cols < f.cols - 1) next.add(cell + 1);
        if (cell >= f.cols) next.add(cell - f.cols);
        if (cell < f.mines.length - f.cols) next.add(cell + f.cols);
        return next;
    }

    /** From every square a player can reach from {@code from} without a mine: the square they came from. */
    private static int[] reachable(Field f, int from) {
        int[] cameFrom = new int[f.mines.length];
        Arrays.fill(cameFrom, -1);
        cameFrom[from] = from;
        Deque<Integer> todo = new ArrayDeque<>(List.of(from));
        while (!todo.isEmpty()) {
            int cell = todo.poll();
            for (int next : beside(f, cell)) {
                if (f.mines[next] || cameFrom[next] >= 0) continue;
                cameFrom[next] = cell;
                todo.add(next);
            }
        }
        return cameFrom;
    }

    /** Walks the player to a square over squares without mines, knowing where the mines lie as only the server does. */
    private void walk(String user, int target) {
        Field f = field(user);
        int[] cameFrom = reachable(f, f.at);
        assertThat(cameFrom[target]).as("there is a way").isNotNegative();
        List<Integer> way = new ArrayList<>();
        for (int cell = target; cell != f.at; cell = cameFrom[cell]) way.add(cell);
        for (int cell : way.reversed()) step(user, cell);
        assertThat(field(user) == f ? f.at : target).isEqualTo(target);
    }

    private void walkToTheChest(String user) {
        Field f = field(user);
        int[] cameFrom = reachable(f, f.at);
        for (int col = 0; col < f.cols; col++) {
            if (cameFrom[col] >= 0) {
                walk(user, col);
                return;
            }
        }
        throw new AssertionError("no way to the chest");
    }

    /** Walks next to a mine and steps on it; returns the square of the mine. */
    private int blowUp(String user) {
        Field f = field(user);
        int[] cameFrom = reachable(f, f.at);
        for (int cell = f.mines.length - 1; cell >= 0; cell--) {
            if (cameFrom[cell] < 0) continue;
            for (int next : beside(f, cell)) {
                if (!f.mines[next] || f.seen[next]) continue;
                walk(user, cell);
                step(user, next);
                return next;
            }
        }
        throw new AssertionError("no mine to step on");
    }

    @Test
    void everyPlayerStartsOnTheSameFieldAtTheShoreAndTheHostGetsNone() {
        JsonNode v = view("s0");
        assertThat(v.path("level").asInt()).isEqualTo(1);
        assertThat(v.path("cols").asInt()).isEqualTo(6);
        assertThat(v.path("rows").asInt()).isEqualTo(9);
        assertThat(v.path("cells")).hasSize(54).noneMatch(c -> c.asInt() == DigEngine.MINE);
        assertThat(v.path("at").asInt()).as("the middle of the shore").isEqualTo(8 * 6 + 3);
        for (int col = 0; col < 6; col++) assertThat(v.path("cells").get(8 * 6 + col).asInt()).as("the shore is known").isNotNegative();
        assertThat(v.path("done").asBoolean()).isFalse();
        assertThat(v.path("scans").asInt()).isZero();
        assertThat(view("s1").toString()).as("the class races on the same field").isEqualTo(v.toString());
        assertThat(wires.get("teacher").last("dig")).isNull();
    }

    @Test
    void everyFieldHasMinesNoneInACampAndAWayToTheChest() {
        for (long seed = 1; seed <= 60; seed++) {
            for (int level = 1; level <= 9; level++) {
                Field f = DigEngine.make(seed, level);
                int[] plan = DigEngine.FIELDS[Math.min(level, DigEngine.FIELDS.length) - 1];
                assertThat(f.cols).isEqualTo(plan[0]);
                assertThat(f.rows).isEqualTo(plan[1]);
                int mines = 0;
                for (int cell = 0; cell < f.mines.length; cell++) {
                    if (!f.mines[cell]) continue;
                    mines++;
                    assertThat(DigEngine.camp(f, cell / f.cols)).as("no mine in a camp, seed %d level %d", seed, level).isFalse();
                    assertThat(f.seen[cell]).isFalse();
                }
                assertThat(mines).isGreaterThanOrEqualTo(2);
                int[] cameFrom = reachable(f, f.at);
                assertThat(Arrays.stream(cameFrom, 0, f.cols).anyMatch(from -> from >= 0)).as("a way to the chest, seed %d level %d", seed, level).isTrue();
                assertThat(DigEngine.make(seed, level).mines).as("the same seed gives the same field").isEqualTo(f.mines);
            }
        }
        assertThat(DigEngine.make(1, 1).mines).isNotEqualTo(DigEngine.make(2, 1).mines);
    }

    @Test
    void whereTheMinesLieNeverLeavesTheServer() {
        JsonNode v = view("s0");
        assertThat(v.propertyNames()).containsExactly("level", "cols", "rows", "cells", "at", "campEvery", "scans", "used", "blasts", "blast", "done", "place", "gained", "score");
        Field f = field("s0");
        for (int cell = 0; cell < f.mines.length; cell++) {
            if (!f.seen[cell]) assertThat(v.path("cells").get(cell).asInt()).isEqualTo(DigEngine.HIDDEN);
        }
        tick();
        assertThat(wires.get("s0").last("dig.crowd").toString()).doesNotContain("mines").doesNotContain("cells");
    }

    @Test
    void aStepGoesOnlyToASquareNextToThePlayerAndEveryNewRowPays() {
        Field f = field("s0");
        int start = f.at;
        step("s0", start - 2 * f.cols);
        assertThat(error("s0")).isEqualTo("BAD_MOVE");
        step("s0", -1);
        step("s0", start - f.cols - 1);
        assertThat(f.at).as("no jumps, no corners").isEqualTo(start);
        step("s0", start + 1);
        assertThat(f.at).isEqualTo(start + 1);
        assertThat(f.points).as("along the shore pays nothing").isZero();
        // Up the way without mines, one row.
        int[] cameFrom = reachable(f, f.at);
        int above = -1;
        for (int col = 0; col < f.cols && above < 0; col++) if (cameFrom[7 * f.cols + col] >= 0 && !f.mines[8 * f.cols + col]) above = 7 * f.cols + col;
        walk("s0", above);
        assertThat(f.points).isEqualTo(DigEngine.ROW_POINTS);
        assertThat(view("s0").path("cells").get(above).asInt()).as("the square under the player is known").isEqualTo(DigEngine.around(f, above));
        walk("s0", start);
        walk("s0", above);
        assertThat(f.points).as("a row pays once").isEqualTo(DigEngine.ROW_POINTS);
    }

    @Test
    void aMineBlowsThePlayerBackToTheLastCampStaysKnownAndTakesNoPoints() {
        Field f = field("s0");
        int mine = blowUp("s0");
        int points = f.points;
        assertThat(f.at).isEqualTo(f.camp);
        assertThat(DigEngine.camp(f, f.at / f.cols)).isTrue();
        assertThat(f.blasts).isEqualTo(1);
        JsonNode v = view("s0");
        assertThat(v.path("blast").asInt()).isEqualTo(mine);
        assertThat(v.path("cells").get(mine).asInt()).isEqualTo(DigEngine.MINE);
        assertThat(v.path("score").asInt()).isEqualTo(points);
        // Nobody walks into a mine they know of.
        for (int next : beside(f, mine)) {
            if (f.mines[next] || reachable(f, f.at)[next] < 0) continue;
            walk("s0", next);
            step("s0", mine);
            assertThat(f.at).isEqualTo(next);
            break;
        }
        assertThat(f.blasts).isEqualTo(1);
    }

    @Test
    void aCampFartherOnIsWhereTheNextBlastThrowsBackTo() {
        Field f = field("s0");
        int[] cameFrom = reachable(f, f.at);
        int inCamp = -1;
        for (int col = 0; col < f.cols && inCamp < 0; col++) if (cameFrom[4 * f.cols + col] >= 0) inCamp = 4 * f.cols + col;
        walk("s0", inCamp);
        assertThat(f.camp).isEqualTo(inCamp);
        // The nearest mine from here is searched from the far end, so it lies beyond the camp when there is one.
        for (int next : beside(f, inCamp)) assertThat(f.mines[next]).isFalse();
        int mine = -1;
        for (int cell = 0; cell < 4 * f.cols && mine < 0; cell++) {
            if (!f.mines[cell]) continue;
            for (int next : beside(f, cell)) if (!f.mines[next] && reachable(f, f.at)[next] >= 0 && mine < 0) {
                walk("s0", next);
                step("s0", cell);
                mine = cell;
            }
        }
        if (mine >= 0) assertThat(f.at).isEqualTo(f.camp);
        assertThat(f.camp / f.cols).as("the camp is never behind the one reached").isLessThanOrEqualTo(4);
    }

    @Test
    void theChestPaysTheFirstMoreThanTheSecondStandsStillAndOpensTheNextField() {
        walkToTheChest("s0");
        Field f = field("s0");
        assertThat(f.done).isTrue();
        assertThat(f.place).isEqualTo(1);
        assertThat(f.gained).isEqualTo(DigEngine.CHEST_POINTS + 50 + DigEngine.CLEAN_POINTS);
        assertThat(f.points).isEqualTo(f.gained + 8 * DigEngine.ROW_POINTS);
        assertThat(room.players.get("s0").score).isEqualTo(f.points);
        int at = f.at;
        step("s0", at + f.cols);
        assertThat(f.at).as("a field that is done stands still").isEqualTo(at);

        walkToTheChest("s1");
        assertThat(field("s1").place).isEqualTo(2);
        assertThat(field("s1").gained).isEqualTo(DigEngine.CHEST_POINTS + 30 + DigEngine.CLEAN_POINTS);

        send("s0", "dig.next", Map.of());
        Field second = field("s0");
        assertThat(second.level).isEqualTo(2);
        assertThat(second.cols).isEqualTo(7);
        assertThat(second.points).isEqualTo(f.points);
        assertThat(view("s0").path("done").asBoolean()).isFalse();
        // The field after is the same one for the next player who gets there.
        send("s1", "dig.next", Map.of());
        assertThat(field("s1").mines).isEqualTo(second.mines);
        assertThat(room.players.get("s0").stage).isEqualTo(2);
    }

    @Test
    void theNextFieldOpensOnlyAfterTheChest() {
        send("s0", "dig.next", Map.of());
        assertThat(field("s0").level).isEqualTo(1);
    }

    @Test
    void aBlastCostsPartOfTheCleanBonusButNeverTheChest() {
        blowUp("s0");
        walkToTheChest("s0");
        assertThat(field("s0").gained).isEqualTo(DigEngine.CHEST_POINTS + 50 + DigEngine.CLEAN_POINTS - DigEngine.BLAST_POINTS);
    }

    @Test
    void aRightAnswerBringsAScanThatShowsTheSquaresAroundAndAWrongOneBringsNothing() {
        Field f = field("s0");
        send("s0", "dig.scan", Map.of());
        assertThat(error("s0")).isEqualTo("NO_SCANS");
        answer("s0", false);
        assertThat(f.scans).isZero();
        answer("s0", true);
        assertThat(view("s0").path("scans").asInt()).isEqualTo(1);
        int points = f.points;
        send("s0", "dig.scan", Map.of());
        JsonNode v = view("s0");
        assertThat(v.path("scans").asInt()).isZero();
        assertThat(v.path("used").asInt()).isEqualTo(1);
        assertThat(v.path("score").asInt()).isEqualTo(points);
        int x = f.at % f.cols;
        int y = f.at / f.cols;
        for (int cell = 0; cell < f.mines.length; cell++) {
            if (Math.abs(cell % f.cols - x) > DigEngine.SCAN_REACH || Math.abs(cell / f.cols - y) > DigEngine.SCAN_REACH) continue;
            assertThat(v.path("cells").get(cell).asInt()).as("square %d is shown", cell).isEqualTo(f.mines[cell] ? DigEngine.MINE : DigEngine.around(f, cell));
        }
    }

    @Test
    void everybodyIsToldWhereTheOthersStand() {
        Field f = field("s0");
        step("s0", f.at + 1);
        tick();
        JsonNode crowd = wires.get("s1").last("dig.crowd").path("crowd");
        assertThat(crowd).hasSize(2);
        assertThat(crowd).anySatisfy(row -> {
            assertThat(row.path("playerId").asString()).isEqualTo("s0");
            assertThat(row.path("displayName").asString()).isEqualTo("Student 0");
            assertThat(row.path("level").asInt()).isEqualTo(1);
            assertThat(row.path("at").asInt()).isEqualTo(f.at);
        });
        int told = wires.get("s1").received.size();
        tick();
        assertThat(wires.get("s1").received.stream().skip(told).filter(n -> n.path("type").asString("").equals("dig.crowd"))).as("nothing moved, nothing sent").isEmpty();
    }

    @Test
    void theFieldIsStillThereAfterALostConnectionAndStandsStillWhilePaused() {
        Field f = field("s0");
        step("s0", f.at + 1);
        String before = view("s0").toString();
        manager.disconnect(room, wires.get("s0").conn);
        connect("s0");
        assertThat(view("s0").toString()).isEqualTo(before);
        send("teacher", "host.pause", Map.of());
        int at = f.at;
        step("s0", at - 1);
        assertThat(f.at).isEqualTo(at);
    }

    @Test
    void aClientReportingProgressGainsNothing() {
        send("s0", "progress", Map.of("value", 9_999, "stage", 1, "lives", 0, "activity", ""));
        assertThat(room.players.get("s0").score).isZero();
    }
}
