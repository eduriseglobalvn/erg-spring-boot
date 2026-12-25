package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Rules;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.game.SeaEngine.Fleet;
import com.erg.ergspringboot.lms.internal.game.SeaEngine.Seat;
import com.erg.ergspringboot.lms.internal.game.SeaEngine.Ship;
import com.erg.ergspringboot.lms.internal.game.SeaEngine.Table;
import com.erg.ergspringboot.lms.internal.quiz.runtime.GradingEngine;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The SEA game over the room's socket logic: what a turn gives, what a player is told, and what stays on the server. */
class SeaEngineTest {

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
        room.id = "sea-1";
        room.tenantId = "t";
        room.gameType = "SEA";
        room.hostUserId = "teacher";
        room.durationMinutes = 10;
        room.rules = new Rules(false, false, true, true, true, "LESSON");
        for (int i = 0; i < 10; i++) room.roster.put("s" + i, "Student " + i);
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

    /** Answers this turn's question the way the client does: asks for the round, answers, closes it. */
    private void answer(String user, boolean right) {
        now += 400;
        send(user, "round.request", Map.of("kind", "SHOT"));
        Player p = room.players.get(user);
        send(user, "answer", Map.of("questionId", room.questions.get(p.current).id, "answer", Map.of("choiceId", right ? "a" : "b")));
        send(user, "next", Map.of());
    }

    private Table table(String user) {
        return room.sea.get(room.players.get(user).team);
    }

    private Seat seat(String user) {
        return table(user).seats.get(user);
    }

    private JsonNode view(String user) {
        return wires.get(user).last("sea");
    }

    private String lastError(String user) {
        return wires.get(user).last("error").path("code").asString("");
    }

    /** A square of the fleet with a ship part that is not hit yet, or -1. */
    private static int shipCell(Fleet fleet) {
        for (Ship ship : fleet.ships) for (int cell : ship.cells) if (fleet.shot[cell] == 0) return cell;
        return -1;
    }

    private static int waterCell(Fleet fleet) {
        Set<Integer> ships = new HashSet<>();
        for (Ship ship : fleet.ships) for (int cell : ship.cells) ships.add(cell);
        for (int cell = 0; cell < SeaEngine.CELLS; cell++) if (!ships.contains(cell) && fleet.shot[cell] == 0) return cell;
        return -1;
    }

    @Test
    void aRoomStartsInPairsAndAnOddClassHasOneRingOfThree() {
        connect("s0", "s1", "s2", "s3", "s4");
        assertThat(room.mode).isEqualTo("DUEL");
        start();
        assertThat(room.sea).hasSize(2);
        assertThat(room.sea.values().stream().map(t -> t.order.size()).sorted().toList()).containsExactly(2, 3);
        Table ring = room.sea.values().stream().filter(t -> t.order.size() == 3).findFirst().orElseThrow();
        // Everybody of the ring shoots at somebody else, and is shot at by one player.
        Set<String> targets = new HashSet<>();
        for (String id : ring.order) targets.add(view(id).path("target").path("name").asString(""));
        assertThat(targets).hasSize(3);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        assertThat(view("s0").path("mine").path("ships")).hasSize(4);
        assertThat(wires.get("teacher").last("sea")).isNull();
    }

    @Test
    void aRightAnswerBringsShellsAndAWrongOneNone() {
        connect("s0", "s1");
        start();
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        assertThat(view("s1").path("target").path("answered").asBoolean()).isTrue();
        answer("s1", false);
        // Both answered: nobody waits for the clock.
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(view("s0").path("shells").asInt()).isEqualTo(2);
        assertThat(view("s1").path("shells").asInt()).isZero();
        assertThat(room.players.get("s0").score).isEqualTo(SeaEngine.RIGHT_POINTS);

        send("s1", "sea.fire", Map.of("cell", 0));
        assertThat(lastError("s1")).isEqualTo("NO_SHELL");

        Fleet fleet = seat("s1").fleet;
        int hit = shipCell(fleet);
        send("s0", "sea.fire", Map.of("cell", hit));
        assertThat(view("s0").path("target").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);
        assertThat(view("s1").path("mine").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);
        send("s0", "sea.fire", Map.of("cell", hit));
        assertThat(lastError("s0")).isEqualTo("BAD_CELL");
        int miss = waterCell(fleet);
        send("s0", "sea.fire", Map.of("cell", miss));
        assertThat(view("s0").path("target").path("shot").get(miss).asInt()).isEqualTo(SeaEngine.MISS);
        assertThat(room.players.get("s0").score).isEqualTo(SeaEngine.RIGHT_POINTS + SeaEngine.HIT_POINTS);
        // No shell left with anybody: the turn is shown, then the next one asks again.
        assertThat(view("s0").path("phase").asString("")).isEqualTo("SHOW");
        pass(SeaEngine.SHOW_MS);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        assertThat(view("s0").path("turn").asInt()).isEqualTo(2);
        assertThat(view("s0").path("right").isNull()).isTrue();
    }

    @Test
    void aShipAfloatNeverLeavesTheServer() {
        connect("s0", "s1");
        start();
        answer("s0", true);
        answer("s1", true);
        Ship small = seat("s1").fleet.ships.get(3);
        send("s0", "sea.fire", Map.of("cell", small.cells[0]));
        JsonNode target = view("s0").path("target");
        assertThat(target.path("sunk")).isEmpty();
        assertThat(target.has("ships")).isFalse();
        // The state a new connection gets tells no more than the messages do.
        connect("s0");
        JsonNode state = wires.get("s0").last("room.state").path("sea");
        assertThat(state.path("target").has("ships")).isFalse();
        assertThat(state.path("target").path("sunk")).isEmpty();
        assertThat(state.path("mine").path("ships")).hasSize(4);

        send("s0", "sea.fire", Map.of("cell", small.cells[1]));
        JsonNode sunk = view("s0").path("target").path("sunk");
        assertThat(sunk).hasSize(1);
        assertThat(sunk.get(0).toString()).isEqualTo("[" + small.cells[0] + "," + small.cells[1] + "]");
        assertThat(room.players.get("s0").score).isEqualTo(SeaEngine.RIGHT_POINTS + 2 * SeaEngine.HIT_POINTS + SeaEngine.SINK_POINTS);
        assertThat(room.players.get("s1").lives).isEqualTo(3);
    }

    @Test
    void theClockMovesATurnOnAndFiresTheShellsThatAreLeft() {
        connect("s0", "s1");
        start();
        answer("s0", true);
        pass(SeaEngine.ASK_MS - 1_000);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        // A paused room keeps its deadlines where they were.
        send("teacher", "host.pause", Map.of());
        now += 60_000;
        send("teacher", "host.resume", Map.of());
        pass(250);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        pass(1_000);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(seat("s1").right).isFalse();

        pass(SeaEngine.FIRE_MS);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("SHOW");
        int shots = 0;
        for (int mark : seat("s1").fleet.shot) if (mark != 0) shots++;
        assertThat(shots).isEqualTo(2);
    }

    @Test
    void aPlayerWhoLeftDoesNotKeepTheOtherWaiting() {
        connect("s0", "s1");
        start();
        manager.disconnect(room, wires.get("s1").conn);
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(view("s0").path("target").path("online").asBoolean()).isFalse();
    }

    @Test
    void threeRightAnswersInARowBringAThirdShell() {
        connect("s0", "s1");
        start();
        for (int turn = 0; turn < 2; turn++) {
            answer("s0", true);
            answer("s1", false);
            pass(SeaEngine.FIRE_MS);
            pass(SeaEngine.SHOW_MS);
        }
        answer("s0", true);
        assertThat(seat("s0").shells).isEqualTo(3);
    }

    @Test
    void aSunkFleetPaysAndANewOneComesWithTheNextTurn() {
        connect("s0", "s1");
        start();
        Fleet fleet = seat("s1").fleet;
        // All but one ship part are hit already.
        for (Ship ship : fleet.ships) {
            for (int cell : ship.cells) {
                fleet.shot[cell] = SeaEngine.HIT;
                ship.hits++;
            }
        }
        Ship last = fleet.ships.get(0);
        last.hits--;
        fleet.shot[last.cells[0]] = 0;
        answer("s0", true);
        answer("s1", false);
        send("s0", "sea.fire", Map.of("cell", last.cells[0]));
        assertThat(room.players.get("s0").score)
                .isEqualTo(SeaEngine.RIGHT_POINTS + SeaEngine.HIT_POINTS + SeaEngine.SINK_POINTS + SeaEngine.FLEET_POINTS);
        // The second shell has nothing to hit.
        assertThat(view("s0").path("phase").asString("")).isEqualTo("SHOW");
        assertThat(view("s0").path("target").path("sunk")).hasSize(4);
        pass(SeaEngine.SHOW_MS);
        assertThat(view("s0").path("target").path("no").asInt()).isEqualTo(2);
        assertThat(view("s0").path("target").path("sunk")).isEmpty();
        assertThat(view("s1").path("mine").path("no").asInt()).isEqualTo(2);
        assertThat(room.players.get("s1").lives).isEqualTo(4);

        send("teacher", "host.end", Map.of());
        JsonNode rows = wires.get("teacher").last("room.ended").path("final");
        assertThat(rows.get(0).path("displayName").asString("")).isEqualTo("Student 0");
        assertThat(rows.get(0).path("score").asInt()).isEqualTo(room.players.get("s0").score);
    }

    @Test
    void aPlayerAloneShootsTheFleetOfTheServer() {
        connect("s0");
        start();
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(view("s0").path("target").path("name").asString("x")).isEmpty();
        int hit = shipCell(table("s0").ghost.fleet);
        send("s0", "sea.fire", Map.of("cell", hit));
        assertThat(view("s0").path("target").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);

        // Somebody who comes late sits down with the one who was alone, and they shoot at each other.
        connect("s1");
        pass(250);
        assertThat(table("s1")).isSameAs(table("s0"));
        assertThat(view("s0").path("target").path("name").asString("")).isEqualTo("Student 1");
        assertThat(view("s1").path("target").path("name").asString("")).isEqualTo("Student 0");
    }

    @Test
    void aFleetLiesInsideTheSeaAndNoShipsShareASquare() {
        SeaEngine engine = new SeaEngine(new Random(7));
        for (int round = 0; round < 300; round++) {
            Fleet fleet = engine.deploy(1);
            Set<Integer> cells = new HashSet<>();
            for (Ship ship : fleet.ships) {
                boolean across = ship.cells[1] - ship.cells[0] == 1;
                for (int i = 0; i < ship.cells.length; i++) {
                    assertThat(ship.cells[i]).isBetween(0, SeaEngine.CELLS - 1);
                    assertThat(cells.add(ship.cells[i])).isTrue();
                    if (i > 0) assertThat(ship.cells[i] - ship.cells[i - 1]).isEqualTo(across ? 1 : SeaEngine.SIDE);
                }
                // A ship along a row stays in that row.
                if (across) assertThat(ship.cells[0] / SeaEngine.SIDE).isEqualTo(ship.cells[ship.cells.length - 1] / SeaEngine.SIDE);
            }
            assertThat(fleet.ships.stream().map(ship -> ship.cells.length).toList()).containsExactly(4, 3, 2, 2);
        }
    }
}
