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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The DIG game over the room's socket logic: what a move does, what a key buys, what a player is told, and what stays on the server. */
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

    private void move(String user, int from, int to) {
        send(user, "dig.move", Map.of("from", from, "to", to));
    }

    private void answer(String user, boolean right) {
        now += 400;
        send(user, "round.request", Map.of("kind", "UNLOCK"));
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private Field field(String user) {
        return room.dig.get(user);
    }

    private JsonNode view(String user) {
        return wires.get(user).last("dig");
    }

    @RepeatedTest(20)
    void everyPlayerStartsOnTheSameSmallBoardThatShowsWhatToDoAndTheHostGetsNone() {
        Field f = field("s0");
        JsonNode v = view("s0");
        assertThat(v.path("level").asInt()).isEqualTo(1);
        assertThat(v.path("side").asInt()).isEqualTo(4);
        assertThat(v.path("cells")).hasSize(16).filteredOn(c -> c.asInt() == DigEngine.MINE).hasSize(2);
        assertThat(v.path("wrong").asInt()).isPositive();
        assertThat(v.path("done").asBoolean()).isFalse();
        assertThat(v.path("keys").asInt()).isZero();
        assertThat(v.path("par").asInt()).isEqualTo(1);
        assertThat(view("s1").path("cells").toString()).as("the class plays the same boards").isEqualTo(v.path("cells").toString());
        assertThat(wires.get("teacher").last("dig")).isNull();
        // The first board teaches: its hint is there for free, and following it finishes the board.
        move("s0", v.path("hint").get(0).asInt(), v.path("hint").get(1).asInt());
        assertThat(f.done()).isTrue();
    }

    @Test
    void everyBoardIsOnePieceUnfinishedAndCanBeFinishedFromItsHiddenLayout() {
        for (long seed = 1; seed <= 40; seed++) {
            for (int level = 1; level <= 12; level++) {
                Field f = DigEngine.make(seed, level);
                int[] plan = DigEngine.BOARDS[Math.min(level, DigEngine.BOARDS.length) - 1];
                assertThat(f.side).isEqualTo(plan[0]);
                assertThat(DigEngine.connected(f)).isTrue();
                assertThat(f.wrong).as("seed %s level %s starts unfinished", seed, level).isPositive();
                assertThat(Arrays.stream(f.cells).filter(c -> c >= DigEngine.MINE).count()).isBetween(2L, (long) plan[2]);
                assertThat(Arrays.stream(f.cells).filter(c -> c == DigEngine.LOCKED).count()).isLessThanOrEqualTo(plan[4]);
                assertThat(f.par).isBetween(1, plan[3]);
                for (int cell = 0; cell < f.cells.length; cell++) {
                    if (f.cells[cell] == DigEngine.LOCKED) assertThat(f.home[cell]).as("a locked mine is where it belongs").isTrue();
                    if (f.cells[cell] >= DigEngine.MINE) f.cells[cell] = DigEngine.FREE;
                }
                for (int cell = 0; cell < f.cells.length; cell++) if (f.home[cell]) f.cells[cell] = DigEngine.MINE;
                assertThat(DigEngine.wrong(f)).as("the hidden layout shows nothing above 1").isZero();
                assertThat(DigEngine.make(seed, level).cells).isEqualTo(DigEngine.make(seed, level).cells);
            }
        }
    }

    @Test
    void theLayoutTheBoardWasMadeFromNeverLeavesTheServer() {
        move("s0", mineAt(field("s0")), free(field("s0")));
        for (JsonNode message : wires.get("s0").received) assertThat(message.toString()).doesNotContain("home");
        assertThat(view("s0").properties().stream().map(Map.Entry::getKey))
                .containsExactly("level", "side", "cells", "keys", "moves", "par", "wrong", "done", "gained", "score", "hint");
    }

    @Test
    void movingIsFreeAndAMineOnlyGoesToAFreeSquare() {
        Field f = field("s0");
        int from = mineAt(f);
        int to = free(f);
        move("s0", from, to);
        assertThat(f.cells[from]).isEqualTo(DigEngine.FREE);
        assertThat(f.cells[to]).isEqualTo(DigEngine.MINE);
        assertThat(view("s0").path("moves").asInt()).isEqualTo(1);
        assertThat(wires.get("s0").last("error")).as("no key is needed to move").isNull();
        int other = 15;
        while (f.cells[other] != DigEngine.MINE) other--;
        f.cells[free(f)] = DigEngine.HOLE;
        int hole = 0;
        while (f.cells[hole] != DigEngine.HOLE) hole++;
        f.cells[other] = DigEngine.LOCKED;
        for (int[] bad : new int[][] {{to, other}, {free(f), to}, {to, hole}, {other, free(f)}, {to, 16}, {-1, free(f)}}) {
            wires.get("s0").received.clear();
            move("s0", bad[0], bad[1]);
            assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("BAD_MOVE");
        }
        assertThat(f.moves).isEqualTo(1);
    }

    @Test
    void aFinishedBoardPaysStandsStillAndAKeyFromARightAnswerOpensTheNextOne() {
        Field f = field("s0");
        Player p = room.players.get("s0");
        solve("s0");
        assertThat(f.done()).isTrue();
        assertThat(f.moves).isEqualTo(f.par);
        assertThat(view("s0").path("gained").asInt()).isEqualTo(DigEngine.BOARD_POINTS + DigEngine.NEAT_POINTS);
        assertThat(p.score).isEqualTo(150);
        move("s0", mineAt(f), free(f));
        assertThat(f.moves).as("a finished board stands still").isEqualTo(f.par);

        send("s0", "dig.next", Map.of());
        assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("NO_KEYS");
        answer("s0", false);
        assertThat(f.keys).isZero();
        answer("s0", true);
        assertThat(view("s0").path("keys").asInt()).isEqualTo(1);
        assertThat(p.score).as("an answer brings a key, not points").isEqualTo(150);
        send("s0", "dig.next", Map.of());
        Field next = field("s0");
        assertThat(next.level).isEqualTo(2);
        assertThat(next.side).isEqualTo(5);
        assertThat(next.keys).isZero();
        assertThat(view("s0").path("hint").isNull()).as("only the first board hints for free").isTrue();
        assertThat(p.score).isEqualTo(150);
        assertThat(p.stage).isEqualTo(2);
    }

    @Test
    void movesOverTheShortestWayCostPartOfTheBonusButNeverTheBoard() {
        Field f = field("s0");
        int mine = mineAt(f);
        int spare = free(f);
        for (int i = 0; i < 4; i++) {
            move("s0", mine, spare);
            if (f.done()) break;
            move("s0", spare, mine);
        }
        if (!f.done()) solve("s0");
        int over = f.moves - f.par;
        assertThat(f.gained).isEqualTo(DigEngine.BOARD_POINTS + Math.max(0, DigEngine.NEAT_POINTS - DigEngine.SLIP_POINTS * over));
        f.moves = 99;
        f.wrong = 1;
        f.cells = DigEngine.make(7, 1).cells;
        f.home = DigEngine.make(7, 1).home;
        solve("s0");
        assertThat(f.gained).isEqualTo(DigEngine.BOARD_POINTS);
    }

    @Test
    void aHintCostsAKeyShowsOneGoodMoveAndFollowingHintsFinishesTheBoard() {
        solve("s0");
        answer("s0", true);
        send("s0", "dig.next", Map.of());
        Field f = field("s0");
        send("s0", "dig.hint", Map.of());
        assertThat(wires.get("s0").last("error").path("code").asString()).isEqualTo("NO_KEYS");
        f.keys = 5;
        send("s0", "dig.hint", Map.of());
        send("s0", "dig.hint", Map.of());
        assertThat(f.keys).as("a hint on screen is not paid twice").isEqualTo(4);
        while (!f.done()) {
            send("s0", "dig.hint", Map.of());
            JsonNode hint = view("s0").path("hint");
            assertThat(f.cells[hint.get(0).asInt()]).isEqualTo(DigEngine.MINE);
            assertThat(f.home[hint.get(1).asInt()]).isTrue();
            move("s0", hint.get(0).asInt(), hint.get(1).asInt());
            assertThat(view("s0").path("hint").isNull()).isTrue();
        }
        assertThat(f.moves).isEqualTo(f.par);
        assertThat(f.keys).isEqualTo(5 - f.par);
    }

    @Test
    void theBoardIsStillThereAfterALostConnectionAndStandsStillWhilePaused() {
        move("s0", mineAt(field("s0")), free(field("s0")));
        String cells = view("s0").path("cells").toString();
        manager.disconnect(room, wires.get("s0").conn);
        connect("s0");
        assertThat(view("s0").path("cells").toString()).isEqualTo(cells);
        send("teacher", "host.pause", Map.of());
        int moves = field("s0").moves;
        move("s0", mineAt(field("s0")), free(field("s0")));
        assertThat(field("s0").moves).isEqualTo(moves);
    }

    @Test
    void aClientReportingProgressGainsNothing() {
        send("s0", "progress", Map.of("value", 9_999, "stage", 1, "lives", 0, "activity", ""));
        assertThat(room.players.get("s0").score).isZero();
    }

    /** Brings every mine that is out of place to a free square of the hidden layout. */
    private void solve(String user) {
        Field f = field(user);
        for (int from = 0; from < f.cells.length; from++) {
            if (f.cells[from] != DigEngine.MINE || f.home[from]) continue;
            int to = 0;
            while (!f.home[to] || f.cells[to] != DigEngine.FREE) to++;
            move(user, from, to);
        }
    }

    private static int mineAt(Field f) {
        int i = 0;
        while (f.cells[i] != DigEngine.MINE) i++;
        return i;
    }

    private static int free(Field f) {
        int i = 0;
        while (f.cells[i] != DigEngine.FREE) i++;
        return i;
    }
}
