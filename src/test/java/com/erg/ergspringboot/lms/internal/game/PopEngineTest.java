package com.erg.ergspringboot.lms.internal.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Pawn;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Table;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Rules of the maze: what pops, what stops it, who is caught, and that power only comes from right answers. */
class PopEngineTest {

    private static final long ZERO = 1_000_000L;
    /** Game time at which the first round's play starts. */
    private static final long PLAY = PopEngine.STATION_MS;

    private final PopEngine engine = new PopEngine(new Random(7));
    private Room room;
    private Table table;
    private long t;

    @BeforeEach
    void seatTwoPlayers() {
        room = new Room();
        room.gameType = PopEngine.TYPE;
        room.status = Status.RUNNING;
        room.clockZero = ZERO;
        join("a");
        join("b");
        at(0);
        table = room.pop.get(1);
        // An empty floor: every test builds the walls and crates it is about.
        Arrays.fill(table.cells, PopEngine.FLOOR);
        at(PLAY + 10);
        PopEngine.drain(table);
    }

    private Player join(String id) {
        Player p = new Player();
        p.userId = id;
        p.displayName = id;
        p.team = 1;
        room.players.put(id, p);
        room.connections.put(id, new Conn(id, false, null));
        return p;
    }

    /** Moves the game clock to {@code time} and lets the engine catch up. */
    private void at(long time) {
        t = time;
        engine.advance(room, ZERO + t);
    }

    private Pawn pawn(String id) {
        return table.pawns.get(id);
    }

    private Player player(String id) {
        return room.players.get(id);
    }

    private void put(String id, int x, int y) {
        Pawn pawn = pawn(id);
        pawn.x = x;
        pawn.y = y;
        pawn.moved = true;
    }

    private static int cell(int x, int y) {
        return y * PopEngine.W + x;
    }

    @SuppressWarnings("unchecked")
    private List<Integer> poppedCells() {
        return (List<Integer>) table.events.stream().filter(e -> "x".equals(e.get("k"))).findFirst().orElseThrow().get("cells");
    }

    @Test
    void aTableIsDealtWithSeatsInOppositeCornersAndRoomToStart() {
        assertThat(pawn("a").seat).isZero();
        assertThat(pawn("b").seat).isEqualTo(1);
        assertThat(List.of(pawn("b").x, pawn("b").y)).containsExactly(PopEngine.W - 1, PopEngine.H - 1);
        at(PopEngine.ROUND_MS);
        // A dealt maze never puts a wall or a crate on a seat or beside it.
        assertThat(table.cells[cell(0, 0)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(1, 0)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(0, 1)]).isEqualTo(PopEngine.FLOOR);
        assertThat(new String(table.cells)).contains("x").contains("#");
    }

    @Test
    void aKernelPopsInACrossAfterItsFuse() {
        put("a", 5, 5);
        assertThat(engine.drop(room, player("a"), ZERO + t)).isTrue();
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS - 100);
        assertThat(table.kernels).hasSize(1);
        at(t + 100);
        assertThat(table.kernels).isEmpty();
        assertThat(poppedCells()).containsExactlyInAnyOrder(cell(5, 5), cell(6, 5), cell(4, 5), cell(5, 6), cell(5, 4));
        assertThat(pawn("a").out).isZero();
    }

    @Test
    void aWallStopsThePopcornAndACrateStopsItAndBreaks() {
        pawn("a").reach = 3;
        table.cells[cell(6, 5)] = PopEngine.WALL;
        table.cells[cell(3, 5)] = PopEngine.CRATE;
        table.cells[cell(2, 5)] = PopEngine.CRATE;
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(poppedCells()).doesNotContain(cell(6, 5), cell(7, 5), cell(2, 5)).contains(cell(4, 5), cell(3, 5), cell(5, 2));
        assertThat(table.cells[cell(3, 5)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(2, 5)]).isEqualTo(PopEngine.CRATE);
        assertThat(table.cells[cell(6, 5)]).isEqualTo(PopEngine.WALL);
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_CRATE);
    }

    @Test
    void aKernelReachedByPopcornPopsAtOnceAndPassesItOn() {
        pawn("a").kernels = 3;
        for (int x : new int[] {3, 4, 5}) {
            put("a", x, 5);
            engine.drop(room, player("a"), ZERO + t);
            t += 500;
        }
        put("a", 0, 0);
        put("b", 6, 5);
        // The first fuse runs out; the other two have a second left.
        at(PLAY + 10 + PopEngine.FUSE_MS);
        assertThat(table.kernels).isEmpty();
        assertThat(poppedCells()).contains(cell(2, 5), cell(6, 5), cell(5, 4));
        assertThat(pawn("a").out).isZero();
        assertThat(pawn("b").downUntil).isPositive();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_CATCH);
    }

    @Test
    void noKernelIsDroppedWhenNoneIsLeftOrOneLiesThere() {
        put("a", 5, 5);
        assertThat(engine.drop(room, player("a"), ZERO + t)).isTrue();
        assertThat(engine.drop(room, player("a"), ZERO + t)).isFalse();
        put("a", 7, 5);
        assertThat(engine.drop(room, player("a"), ZERO + t)).isFalse();
        assertThat(table.kernels).hasSize(1);
        pawn("b").kernels = 2;
        put("b", 5, 5);
        assertThat(engine.drop(room, player("b"), ZERO + t)).isFalse();
    }

    @Test
    void aThingFromACrateLiftsItsOwnPowerAndIsWorthAStarWhenFull() {
        table.items.put(cell(5, 5), "MORE");
        table.items.put(cell(6, 5), "REACH");
        put("a", 4, 5);
        int kernels = pawn("a").kernels;
        pawn("a").reach = PopEngine.MAX_REACH;
        assertThat(engine.move(room, player("a"), 5, 5, ZERO + t)).isTrue();
        assertThat(pawn("a").kernels).isEqualTo(kernels + 1);
        assertThat(player("a").score).isZero();
        pawn("a").steps = 1;
        assertThat(engine.move(room, player("a"), 6, 5, ZERO + t)).isTrue();
        assertThat(pawn("a").reach).isEqualTo(PopEngine.MAX_REACH);
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_STAR);
    }

    @Test
    void ofTwoPlayersReachingForTheSameThingTheFirstStepHasIt() {
        table.items.put(cell(5, 5), "GEM");
        put("a", 4, 5);
        put("b", 6, 5);
        assertThat(engine.move(room, player("a"), 5, 5, ZERO + t)).isTrue();
        assertThat(engine.move(room, player("b"), 5, 5, ZERO + t)).isTrue();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_GEM);
        assertThat(player("b").score).isZero();
        assertThat(table.items).isEmpty();
    }

    @Test
    void aStepMustGoToAFreeSquareBesideThePlayerAndNoFasterThanTheirSpeed() {
        table.cells[cell(1, 0)] = PopEngine.WALL;
        table.cells[cell(0, 1)] = PopEngine.CRATE;
        Player a = player("a");
        assertThat(engine.move(room, a, 1, 0, ZERO + t)).isFalse();
        assertThat(engine.move(room, a, 0, 1, ZERO + t)).isFalse();
        assertThat(engine.move(room, a, -1, 0, ZERO + t)).isFalse();
        put("a", 5, 5);
        assertThat(engine.move(room, a, 7, 5, ZERO + t)).isFalse();
        assertThat(engine.move(room, a, 6, 6, ZERO + t)).isFalse();
        // Two steps of credit, then one step per step time.
        assertThat(engine.move(room, a, 6, 5, ZERO + t)).isTrue();
        assertThat(engine.move(room, a, 7, 5, ZERO + t)).isTrue();
        assertThat(engine.move(room, a, 8, 5, ZERO + t)).isFalse();
        assertThat(engine.spot(room, a)).isEqualTo(Map.of("x", 7, "y", 5));
        t += PopEngine.STEP_MS[0];
        assertThat(engine.move(room, a, 8, 5, ZERO + t)).isTrue();
        // A kernel blocks the way, also its owner's once they stepped off it.
        engine.drop(room, a, ZERO + t);
        t += PopEngine.STEP_MS[0];
        assertThat(engine.move(room, a, 9, 5, ZERO + t)).isTrue();
        t += PopEngine.STEP_MS[0];
        assertThat(engine.move(room, a, 8, 5, ZERO + t)).isFalse();
    }

    @Test
    void nobodyMovesOrDropsAtTheStationOrWhilePaused() {
        at(PopEngine.ROUND_MS + 100);
        assertThat(engine.move(room, player("a"), 1, 0, ZERO + t)).isFalse();
        assertThat(engine.drop(room, player("a"), ZERO + t)).isFalse();
        at(PopEngine.ROUND_MS + PLAY + 100);
        room.status = Status.PAUSED;
        assertThat(engine.move(room, player("a"), 1, 0, ZERO + t)).isFalse();
    }

    @Test
    void aCaughtPlayerIsOutLosesALevelAndComesBackWhereTheyWereCaught() {
        pawn("b").reach = 3;
        put("a", 5, 5);
        put("b", 5, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 5);
        at(t + PopEngine.FUSE_MS);
        Pawn b = pawn("b");
        assertThat(b.downUntil).isEqualTo(t + PopEngine.DOWN_MS);
        assertThat(b.reach).isEqualTo(2);
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_CATCH);
        assertThat(engine.move(room, player("b"), 5, 7, ZERO + t)).isFalse();
        // A balloon waits on their square: just out of the bubble, its splash does not catch them.
        at(t + PopEngine.DOWN_MS - 1000);
        put("a", 5, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + 1000);
        assertThat(b.downUntil).isZero();
        assertThat(List.of(b.x, b.y)).containsExactly(5, 6);
        at(t + PopEngine.FUSE_MS - 1000);
        assertThat(table.kernels).isEmpty();
        assertThat(b.downUntil).isZero();
        // Later it does, but catching somebody who never moved pays nothing.
        at(t + 10);
        put("a", b.x, b.y);
        b.moved = false;
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(b.downUntil).isPositive();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_CATCH);
    }

    @Test
    void ownPopcornCatchesToo() {
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("a").downUntil).isPositive();
        assertThat(player("a").score).isZero();
    }

    @Test
    void aShieldTakesOnePopcornAndWalkingIntoPopcornIsBeingCaught() {
        pawn("b").shield = true;
        put("a", 5, 5);
        put("b", 6, 5);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").shield).isFalse();
        assertThat(pawn("b").downUntil).isZero();
        // The popcorn is still on the floor when the shield's grace is over.
        pawn("b").safeUntil = 0;
        put("b", 7, 5);
        assertThat(engine.move(room, player("b"), 6, 5, ZERO + t + 100)).isTrue();
        assertThat(pawn("b").downUntil).isPositive();
        // Once it is gone the square is safe again.
        put("a", 7, 5);
        at(t + PopEngine.BLAST_MS);
        assertThat(engine.move(room, player("a"), 6, 5, ZERO + t)).isTrue();
        assertThat(pawn("a").downUntil).isZero();
    }

    @Test
    void aRightAnswerWhileOutBringsThePlayerBackEarlyWithOneLevelOnce() {
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        at(t + PopEngine.FUSE_MS);
        long down = pawn("a").downUntil;
        player("a").correct = 1;
        at(t + 500);
        assertThat(pawn("a").downUntil).isEqualTo(t + PopEngine.QUICK_BACK_MS).isLessThan(down);
        assertThat(pawn("a").reach).isEqualTo(2);
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_RIGHT);
        player("a").correct = 3;
        at(t + 100);
        assertThat(pawn("a").reach + pawn("a").kernels + pawn("a").speed).isEqualTo(3);
        assertThat(player("a").score).isEqualTo(3 * PopEngine.SCORE_RIGHT);
    }

    @Test
    void atTheStationTheFirstThreeRightAnswersAreALevelEachAndAFullStationAShield() {
        at(PopEngine.ROUND_MS + 100);
        player("a").correct = 2;
        at(t + 100);
        Pawn a = pawn("a");
        assertThat(List.of(a.reach, a.kernels, a.speed)).containsExactly(2, 2, 0);
        assertThat(a.shield).isFalse();
        player("a").correct = 5;
        at(t + 100);
        assertThat(List.of(a.reach, a.kernels, a.speed)).containsExactly(2, 2, 1);
        assertThat(a.shield).isTrue();
        assertThat(player("a").score).isEqualTo(5 * PopEngine.SCORE_RIGHT);
    }

    @Test
    void anAnswerWhileRunningAboutPaysNothing() {
        at(PLAY + PopEngine.STATION_GRACE_MS + 100);
        player("a").correct = 4;
        at(t + 100);
        Pawn a = pawn("a");
        assertThat(a.reach + a.kernels + a.speed).isEqualTo(2);
        assertThat(player("a").score).isZero();
    }

    @Test
    void aNewRoundDealsANewMazeKeepsTheLevelsAndPaysWhoWasNeverCaught() {
        pawn("a").reach = 4;
        put("a", 5, 5);
        pawn("a").played = true;
        put("b", 5, 6);
        pawn("b").played = true;
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        int before = player("a").score;
        at(PopEngine.ROUND_MS);
        assertThat(table.round).isEqualTo(1);
        assertThat(table.fresh).isTrue();
        assertThat(pawn("a").reach).isEqualTo(4);
        assertThat(pawn("b").downUntil).isZero();
        assertThat(player("a").score).isEqualTo(before + PopEngine.SCORE_UNCAUGHT);
        assertThat(player("b").score).isZero();
        assertThat(new String(table.cells)).isNotEqualTo(".".repeat(PopEngine.W * PopEngine.H));
    }

    @Test
    void aPlayerWhoLostTheConnectionCannotBeCaughtAndALateOneGetsASeat() {
        room.connections.remove("b");
        at(t + 10);
        assertThat(pawn("b").away).isTrue();
        put("a", 5, 5);
        put("b", 5, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").downUntil).isZero();
        assertThat(player("a").score).isZero();
        join("c");
        at(t + 10);
        assertThat(pawn("c").seat).isEqualTo(2);
        assertThat(table.fresh).isTrue();
    }

    @Test
    void everyMazeLeavesTheSeatsOpenAndReachable() {
        for (int layout = 0; layout < PopEngine.LAYOUTS; layout++) {
            boolean[] seen = new boolean[PopEngine.W * PopEngine.H];
            java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>(List.of(0));
            seen[0] = true;
            int open = 0;
            while (!queue.isEmpty()) {
                int at = queue.poll();
                open++;
                for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = at % PopEngine.W + side[0];
                    int y = at / PopEngine.W + side[1];
                    if (x < 0 || y < 0 || x >= PopEngine.W || y >= PopEngine.H || seen[cell(x, y)] || PopEngine.wall(layout, x, y)) continue;
                    seen[cell(x, y)] = true;
                    queue.add(cell(x, y));
                }
            }
            int walls = 0;
            for (int i = 0; i < seen.length; i++) if (PopEngine.wall(layout, i % PopEngine.W, i / PopEngine.W)) walls++;
            // Every square that is not a wall can be walked to once the crates are gone.
            assertThat(open).as("layout " + layout).isEqualTo(seen.length - walls);
        }
    }

    @Test
    void thePetIsOnlyALookAndOnlyOneThatReadsLikeAPet() {
        engine.pet(room, player("a"), "meo:3");
        assertThat(pawn("a").look).isEqualTo("meo:3");
        engine.pet(room, player("a"), "<script>");
        assertThat(pawn("a").look).isEqualTo("meo:3");
        assertThat(engine.view(room, player("a"))).containsKeys("cells", "pawns", "kernels", "items", "rules");
    }
}
