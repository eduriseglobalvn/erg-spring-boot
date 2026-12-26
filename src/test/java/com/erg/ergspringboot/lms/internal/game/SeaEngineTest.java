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
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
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

    /** Starts the match and lets everybody keep the ships the server laid out. */
    private void battle() {
        start();
        wires.forEach((user, wire) -> {
            if (!user.equals("teacher")) send(user, "sea.place", layout(user, BERTHS, true));
        });
    }

    /** The ships of the first level, 4, 3 and 2 long, on the first squares of rows 1 to 3; free on every size of sea. */
    private static final int[] BERTHS = {0, 1, 2};

    private Map<String, Object> layout(String user, int[] rows, boolean ready) {
        // An odd class has seas of two sizes.
        int side = table(user).side;
        List<Map<String, Object>> ships = new ArrayList<>();
        for (int row : rows) ships.add(Map.of("cell", row * side, "across", true));
        return Map.of("ships", ships, "ready", ready);
    }

    private void fire(String user, String target, int cell) {
        send(user, "sea.fire", Map.of("target", target, "cell", cell));
    }

    /** What {@code user} is told of the player {@code of}. */
    private JsonNode rival(String user, String of) {
        for (JsonNode one : view(user).path("rivals")) if (one.path("id").asString("").equals(of)) return one;
        throw new AssertionError(user + " is told nothing of " + of);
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
        for (int cell = 0; cell < fleet.shot.length; cell++) if (!ships.contains(cell) && fleet.shot[cell] == 0) return cell;
        return -1;
    }

    /** Repeated: which players end up in the group of three is drawn at random. */
    @RepeatedTest(20)
    void anOddClassHasOneGroupOfThreeWhereEverybodyShootsAtEverybody() {
        connect("s0", "s1", "s2", "s3", "s4");
        assertThat(room.mode).isEqualTo("BATTLE");
        battle();
        assertThat(room.sea.values().stream().map(t -> t.order.size()).sorted().toList()).containsExactly(2, 3);
        Table three = room.sea.values().stream().filter(t -> t.order.size() == 3).findFirst().orElseThrow();
        assertThat(three.side).isEqualTo(7);
        String a = three.order.get(0);
        String b = three.order.get(1);
        String c = three.order.get(2);
        assertThat(view(a).path("rivals")).hasSize(2);
        for (String id : three.order) answer(id, id.equals(a));
        fire(a, b, 0);
        fire(a, c, 48);
        // One shell on each of the two others, and all three are told who shot at whom.
        assertThat(rival(a, b).path("shot").get(0).asInt()).isEqualTo(SeaEngine.HIT);
        assertThat(rival(a, c).path("shot").get(48).asInt()).isEqualTo(SeaEngine.MISS);
        assertThat(view(c).path("shots").get(0).toString())
                .isEqualTo("{\"by\":\"" + a + "\",\"to\":\"" + b + "\",\"cell\":0,\"hit\":true,\"sunk\":false,\"chest\":false}");
        assertThat(wires.get("teacher").last("sea")).isNull();
    }

    @Test
    void aBiggerGroupHasABiggerSea() {
        connect("s0", "s1", "s2", "s3", "s4");
        send("teacher", "host.settings", Map.of("mode", "BATTLE", "groupSize", 5, "minutes", 10, "options", Map.of()));
        battle();
        assertThat(room.sea).hasSize(1);
        assertThat(view("s0").path("side").asInt()).isEqualTo(9);
        assertThat(view("s0").path("mine").path("shot")).hasSize(81);
        assertThat(view("s0").path("rivals")).hasSize(4);
    }

    @Test
    void playersPlaceTheirShipsBeforeTheFirstQuestion() {
        connect("s0", "s1");
        start();
        assertThat(view("s0").path("phase").asString("")).isEqualTo("PLACE");
        // Two ships on the same row lie on each other.
        send("s0", "sea.place", layout("s0", new int[] {0, 0, 2}, true));
        assertThat(lastError("s0")).isEqualTo("BAD_FLEET");
        // The ship of four would leave the sea on the right.
        send("s0", "sea.place", Map.of("ready", true, "ships", List.of(Map.of("cell", 3, "across", true),
                Map.of("cell", 6, "across", true), Map.of("cell", 12, "across", true))));
        assertThat(lastError("s0")).isEqualTo("BAD_FLEET");
        assertThat(seat("s0").ready).isFalse();

        // Standing up: 4 squares down the last column.
        send("s0", "sea.place", Map.of("ready", true, "ships", List.of(Map.of("cell", 5, "across", false),
                Map.of("cell", 6, "across", true), Map.of("cell", 12, "across", true))));
        assertThat(view("s0").path("mine").path("ships").get(0).toString()).isEqualTo("[5,11,17,23]");
        assertThat(view("s0").path("phase").asString("")).isEqualTo("PLACE");
        assertThat(rival("s1", "s0").path("ready").asBoolean()).isTrue();
        assertThat(rival("s1", "s0").path("sunk")).isEmpty();
        send("s0", "sea.place", layout("s0", BERTHS, true));
        assertThat(lastError("s0")).isEqualTo("NOT_PLACING");
        send("s1", "sea.place", layout("s1", BERTHS, true));
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
    }

    @Test
    void whenThePlacingTimeIsUpTheShipsStayWhereTheyWereLast() {
        connect("s0", "s1");
        start();
        send("s0", "sea.place", layout("s0", BERTHS, false));
        pass(SeaEngine.PLACE_MS);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        assertThat(seat("s0").fleet.ships.get(0).cells).containsExactly(0, 1, 2, 3);
        // Nothing came from the other player: the server laid out that fleet.
        assertThat(seat("s1").fleet.ships).hasSize(3);
    }

    @Test
    void thePetIsOnlyALookAndOnlyAKnownShapeOfTextIsPassedOn() {
        connect("s0", "s1");
        battle();
        send("s0", "sea.pet", Map.of("look", "soi:3"));
        pass(250);
        assertThat(rival("s1", "s0").path("pet").asString("")).isEqualTo("soi:3");
        send("s0", "sea.pet", Map.of("look", "<img src=x>"));
        pass(250);
        assertThat(rival("s1", "s0").path("pet").asString("")).isEqualTo("soi:3");
    }

    @Test
    void aRightAnswerBringsShellsAndAWrongOneNone() {
        connect("s0", "s1");
        battle();
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        assertThat(rival("s1", "s0").path("answered").asBoolean()).isTrue();
        answer("s1", false);
        // Both answered: nobody waits for the clock.
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(view("s0").path("shells").asInt()).isEqualTo(2);
        assertThat(view("s1").path("shells").asInt()).isZero();
        assertThat(room.players.get("s0").score).isEqualTo(SeaEngine.RIGHT_POINTS);

        fire("s1", "s0", 0);
        assertThat(lastError("s1")).isEqualTo("NO_SHELL");

        Fleet fleet = seat("s1").fleet;
        int hit = shipCell(fleet);
        fire("s0", "s1", hit);
        assertThat(rival("s0", "s1").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);
        assertThat(view("s1").path("mine").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);
        fire("s0", "s1", hit);
        assertThat(lastError("s0")).isEqualTo("BAD_CELL");
        int miss = waterCell(fleet);
        fire("s0", "s1", miss);
        assertThat(rival("s0", "s1").path("shot").get(miss).asInt()).isEqualTo(SeaEngine.MISS);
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
        battle();
        answer("s0", true);
        answer("s1", true);
        Ship small = seat("s1").fleet.ships.get(2);
        fire("s0", "s1", small.cells[0]);
        JsonNode target = rival("s0", "s1");
        assertThat(target.path("sunk")).isEmpty();
        assertThat(target.has("ships")).isFalse();
        // The state a new connection gets tells no more than the messages do.
        connect("s0");
        JsonNode state = wires.get("s0").last("room.state").path("sea");
        assertThat(state.path("rivals").get(0).has("ships")).isFalse();
        assertThat(state.path("rivals").get(0).path("sunk")).isEmpty();
        assertThat(state.path("mine").path("ships")).hasSize(3);

        fire("s0", "s1", small.cells[1]);
        JsonNode sunk = rival("s0", "s1").path("sunk");
        assertThat(sunk).hasSize(1);
        assertThat(sunk.get(0).toString()).isEqualTo("[" + small.cells[0] + "," + small.cells[1] + "]");
        assertThat(room.players.get("s0").score).isEqualTo(SeaEngine.RIGHT_POINTS + 2 * SeaEngine.HIT_POINTS + SeaEngine.SINK_POINTS);
        assertThat(room.players.get("s1").lives).isEqualTo(2);
    }

    @Test
    void theClockMovesATurnOnAndFiresTheShellsThatAreLeft() {
        connect("s0", "s1");
        battle();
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
        battle();
        manager.disconnect(room, wires.get("s1").conn);
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(rival("s0", "s1").path("online").asBoolean()).isFalse();
    }

    @Test
    void threeRightAnswersInARowBringAThirdShell() {
        connect("s0", "s1");
        battle();
        for (int turn = 0; turn < 2; turn++) {
            answer("s0", true);
            answer("s1", false);
            pass(SeaEngine.FIRE_MS);
            pass(SeaEngine.SHOW_MS);
        }
        answer("s0", true);
        assertThat(seat("s0").shells).isEqualTo(3);
    }

    /** Takes the group to the start of a level, with the ships of the server. */
    private void toLevel(int level) {
        battle();
        Table t = table("s0");
        while (t.level < level) {
            t.played = SeaEngine.LEVEL_TURNS;
            t.phase = "SHOW";
            t.deadline = 0;
            pass(250);
        }
        assertThat(t.phase).isEqualTo("PLACE");
        pass(SeaEngine.PLACE_AGAIN_MS);
        assertThat(t.phase).isEqualTo("ASK");
    }

    /** Leaves one ship square of the fleet, and tells which. */
    private static int allButOne(Fleet fleet) {
        for (Ship ship : fleet.ships) {
            for (int cell : ship.cells) fleet.shot[cell] = SeaEngine.HIT;
            ship.hits = ship.cells.length;
        }
        Ship last = fleet.ships.get(0);
        last.hits--;
        fleet.shot[last.cells[0]] = 0;
        return last.cells[0];
    }

    @Test
    void aSunkFleetPaysAndTakesTheGroupToTheNextLevel() {
        connect("s0", "s1");
        battle();
        int cell = allButOne(seat("s1").fleet);
        answer("s0", true);
        answer("s1", false);
        fire("s0", "s1", cell);
        int earned = SeaEngine.RIGHT_POINTS + SeaEngine.HIT_POINTS + SeaEngine.SINK_POINTS + SeaEngine.FLEET_POINTS;
        assertThat(room.players.get("s0").score).isEqualTo(earned);
        // The second shell has nothing to hit.
        assertThat(view("s0").path("phase").asString("")).isEqualTo("SHOW");
        assertThat(rival("s0", "s1").path("sunk")).hasSize(3);
        assertThat(rival("s0", "s1").path("down").asBoolean()).isTrue();
        pass(SeaEngine.SHOW_MS);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("PLACE");
        assertThat(view("s0").path("level").asInt()).isEqualTo(2);
        assertThat(view("s0").path("ready").asBoolean()).isFalse();
        assertThat(view("s0").path("champions").toString()).isEqualTo("[\"s0\"]");
        assertThat(room.players.get("s0").score).isEqualTo(earned + SeaEngine.LEVEL_POINTS);
        assertThat(rival("s0", "s1").path("no").asInt()).isEqualTo(2);
        assertThat(rival("s0", "s1").path("sunk")).isEmpty();
        assertThat(room.players.get("s1").lives).isEqualTo(3);

        send("teacher", "host.end", Map.of());
        JsonNode rows = wires.get("teacher").last("room.ended").path("final");
        assertThat(rows.get(0).path("displayName").asString("")).isEqualTo("Student 0");
        assertThat(rows.get(0).path("score").asInt()).isEqualTo(room.players.get("s0").score);
    }

    @Test
    void aLevelIsOverAfterItsTurnsAndTheLastOneGoesOn() {
        connect("s0", "s1");
        battle();
        for (int turn = 0; turn < SeaEngine.LEVEL_TURNS; turn++) {
            assertThat(view("s0").path("turnsLeft").asInt()).isEqualTo(SeaEngine.LEVEL_TURNS - turn);
            answer("s0", false);
            answer("s1", false);
            pass(SeaEngine.SHOW_MS);
        }
        assertThat(view("s0").path("level").asInt()).isEqualTo(2);
        // Nobody got a point: nobody won the level.
        assertThat(view("s0").path("champions")).isEmpty();

        Table t = table("s0");
        t.level = SeaLevels.LAST;
        t.phase = "SHOW";
        t.played = 9;
        t.deadline = 0;
        pass(250);
        assertThat(t.phase).isEqualTo("ASK");
        assertThat(t.level).isEqualTo(SeaLevels.LAST);
    }

    @Test
    void noNewLevelStartsWhenTheMatchIsNearlyOver() {
        connect("s0", "s1");
        battle();
        Table t = table("s0");
        t.phase = "SHOW";
        t.played = SeaEngine.LEVEL_TURNS;
        t.deadline = 0;
        room.endsAt = now + SeaEngine.LEVEL_WORTH_MS - 1;
        pass(250);
        assertThat(t.phase).isEqualTo("ASK");
        assertThat(t.level).isEqualTo(1);
    }

    @RepeatedTest(10)
    void everyLevelCanBePlacedAndNoShipLiesOnARockOrAnotherShip() {
        connect("s0", "s1", "s2");
        send("teacher", "host.settings", Map.of("mode", "BATTLE", "groupSize", 3, "minutes", 30, "options", Map.of()));
        battle();
        Table t = table("s0");
        for (int level = 1; level <= SeaLevels.LAST; level++) {
            SeaLevels.Level rules = SeaLevels.of(level);
            assertThat(t.level).isEqualTo(level);
            assertThat(t.side).isEqualTo(rules.side() + 1);
            assertThat(t.rocks).hasSize(rules.rocks()).doesNotHaveDuplicates();
            for (Seat s : t.seats.values()) {
                Set<Integer> taken = new HashSet<>(t.rocks);
                assertThat(s.fleet.ships.stream().map(ship -> ship.cells.length).toList()).isEqualTo(rules.ships());
                for (Ship ship : s.fleet.ships) {
                    boolean across = ship.cells[1] - ship.cells[0] == 1;
                    for (int i = 0; i < ship.cells.length; i++) {
                        assertThat(ship.cells[i]).isBetween(0, t.side * t.side - 1);
                        assertThat(taken.add(ship.cells[i])).isTrue();
                        if (i > 0) assertThat(ship.cells[i] - ship.cells[i - 1]).isEqualTo(across ? 1 : t.side);
                    }
                    if (across) assertThat(ship.cells[0] / t.side).isEqualTo(ship.cells[ship.cells.length - 1] / t.side);
                }
                assertThat(s.fleet.chests).hasSize(rules.chests()).noneMatch(taken::contains);
            }
            t.phase = "SHOW";
            t.played = SeaEngine.LEVEL_TURNS;
            t.deadline = 0;
            pass(250);
        }
    }

    @Test
    void aRockTakesNoShipAndNoShell() {
        connect("s0", "s1");
        toLevel(2);
        Table t = table("s0");
        t.phase = "PLACE";
        t.deadline = Long.MAX_VALUE;
        t.rocks = new ArrayList<>(List.of(1));
        send("s0", "sea.place", layout("s0", BERTHS, true));
        assertThat(lastError("s0")).isEqualTo("BAD_FLEET");
        send("s0", "sea.place", layout("s0", new int[] {1, 2, 3}, true));
        assertThat(seat("s0").ready).isTrue();
        send("s1", "sea.place", layout("s1", new int[] {1, 2, 3}, true));
        answer("s0", true);
        answer("s1", false);
        fire("s0", "s1", 1);
        assertThat(lastError("s0")).isEqualTo("BAD_CELL");
        assertThat(rival("s0", "s1").path("shot").get(1).asInt()).isEqualTo(SeaEngine.ROCK);
    }

    @Test
    void theRadarCountsShipsForOnePlayerOnlyAndTakesNoShell() {
        connect("s0", "s1");
        toLevel(3);
        answer("s0", true);
        answer("s1", true);
        Fleet fleet = seat("s1").fleet;
        long expected = fleet.ships.stream().flatMapToInt(ship -> java.util.Arrays.stream(ship.cells))
                .filter(cell -> cell / 7 < 3 && cell % 7 < 3).count();
        send("s0", "sea.radar", Map.of("target", "s1", "cell", 5));
        assertThat(lastError("s0")).isEqualTo("BAD_CELL");
        send("s0", "sea.radar", Map.of("target", "s1", "cell", 0));
        JsonNode scan = view("s0").path("scans").get(0);
        assertThat(scan.path("to").asString("")).isEqualTo("s1");
        assertThat(scan.path("count").asLong()).isEqualTo(expected);
        assertThat(view("s0").path("shells").asInt()).isEqualTo(2);
        assertThat(view("s0").path("radars").asInt()).isZero();
        assertThat(view("s1").path("scans")).isEmpty();
        send("s0", "sea.radar", Map.of("target", "s1", "cell", 0));
        assertThat(lastError("s0")).isEqualTo("NO_SHELL");
    }

    @Test
    void aTreasurePaysWhoeverFindsItAndIsAnnouncedToNobody() {
        connect("s0", "s1");
        toLevel(4);
        answer("s0", true);
        answer("s1", false);
        int before = room.players.get("s0").score;
        int cell = seat("s1").fleet.chests.get(0);
        assertThat(view("s1").toString()).doesNotContain("chest");
        fire("s0", "s1", cell);
        assertThat(rival("s0", "s1").path("shot").get(cell).asInt()).isEqualTo(SeaEngine.CHEST);
        assertThat(room.players.get("s0").score).isEqualTo(before + SeaEngine.CHEST_POINTS);
        assertThat(view("s0").path("shots").get(0).path("chest").asBoolean()).isTrue();
        assertThat(seat("s1").fleet.chests).hasSize(4);
    }

    @Test
    void aBigShellFallsOnFourSquaresAndTakesOneShell() {
        connect("s0", "s1");
        toLevel(5);
        answer("s0", true);
        answer("s1", false);
        send("s0", "sea.fire", Map.of("target", "s1", "cell", 7, "big", true));
        assertThat(lastError("s0")).isEqualTo("BAD_CELL");
        send("s0", "sea.fire", Map.of("target", "s1", "cell", 9, "big", true));
        for (int cell : new int[] {9, 10, 17, 18}) assertThat(rival("s0", "s1").path("shot").get(cell).asInt()).isPositive();
        assertThat(view("s0").path("shots")).hasSize(4);
        assertThat(view("s0").path("shells").asInt()).isEqualTo(1);
        send("s0", "sea.fire", Map.of("target", "s1", "cell", 40, "big", true));
        assertThat(lastError("s0")).isEqualTo("NO_SHELL");
    }

    @Test
    void theIceGivesAShellMoreAndTheMoonBringsShellsThatHitBackTwice() {
        connect("s0", "s1");
        toLevel(7);
        answer("s0", true);
        assertThat(seat("s0").shells).isEqualTo(3);
        toLevelAgain(8);
        room.players.get("s0").streak = 0;
        answer("s0", true);
        answer("s1", false);
        assertThat(seat("s0").shells).isEqualTo(2);
        for (int left : new int[] {2, 2, 1, 0}) {
            fire("s0", "s1", shipCell(seat("s1").fleet));
            assertThat(seat("s0").shells).isEqualTo(left);
        }
    }

    private void toLevelAgain(int level) {
        Table t = table("s0");
        t.level = level - 1;
        t.played = SeaEngine.LEVEL_TURNS;
        t.phase = "SHOW";
        t.deadline = 0;
        pass(250);
        pass(SeaEngine.PLACE_AGAIN_MS);
        assertThat(t.level).isEqualTo(level);
    }

    @Test
    void lightningStrikesEverySeaButNeverSinksTheLastShip() {
        connect("s0", "s1");
        toLevel(9);
        assertThat(view("s0").path("shots")).hasSize(2);
        assertThat(view("s0").path("shots").get(0).path("by").asString("")).isEqualTo(SeaEngine.LIGHTNING);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("ASK");
        Fleet fleet = seat("s1").fleet;
        int last = allButOne(fleet);
        // Nothing else is left to strike.
        for (int cell = 0; cell < fleet.shot.length; cell++) if (cell != last && fleet.shot[cell] == 0) fleet.shot[cell] = SeaEngine.MISS;
        answer("s0", false);
        answer("s1", false);
        pass(SeaEngine.SHOW_MS);
        assertThat(fleet.shot[last]).isZero();
        assertThat(seat("s1").fleet).isSameAs(fleet);
    }

    @Test
    void theLastLevelPaysTwiceForAHit() {
        connect("s0", "s1");
        toLevel(SeaLevels.LAST);
        answer("s0", true);
        answer("s1", false);
        int before = room.players.get("s0").score;
        fire("s0", "s1", shipCell(seat("s1").fleet));
        assertThat(room.players.get("s0").score).isEqualTo(before + 2 * SeaEngine.HIT_POINTS);
        assertThat(view("s0").path("turnsLeft").asInt()).isZero();
    }

    @Test
    void aPlayerAloneShootsTheFleetOfTheServer() {
        connect("s0");
        battle();
        answer("s0", true);
        assertThat(view("s0").path("phase").asString("")).isEqualTo("FIRE");
        assertThat(rival("s0", "").path("name").asString("x")).isEmpty();
        int hit = shipCell(table("s0").ghost.fleet);
        fire("s0", "", hit);
        assertThat(rival("s0", "").path("shot").get(hit).asInt()).isEqualTo(SeaEngine.HIT);

        // Somebody who comes late sits down with the one who was alone, and they shoot at each other.
        connect("s1");
        pass(250);
        assertThat(table("s1")).isSameAs(table("s0"));
        assertThat(rival("s0", "s1").path("name").asString("")).isEqualTo("Student 1");
        assertThat(rival("s1", "s0").path("name").asString("")).isEqualTo("Student 0");
    }
}
