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

/** Rules of the maze: what pops, what stops it, who is trapped, and what an answer in a bubble or at a chest does. */
class PopEngineTest {

    private static final long ZERO = 1_000_000L;
    /** Game time at which the first round's play starts. */
    private static final long PLAY = PopEngine.INTRO_MS;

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

    /** An answer as {@link GameEngine} counts it. */
    private void answer(String id, boolean right) {
        player(id).answered++;
        if (right) player(id).correct++;
        at(t + 10);
    }

    /** {@code a} drops a balloon beside {@code b} in the open and steps out of its reach; the balloon bursts. */
    private void trapB() {
        put("a", 5, 5);
        put("b", 5, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
    }

    private List<Object> notes(String what) {
        return table.events.stream().filter(e -> "n".equals(e.get("k")) && what.equals(e.get("what"))).map(e -> e.get("seat")).toList();
    }

    @Test
    void aTableIsDealtWithSeatsInOppositeCornersRoomToStartAndTwoGoldenChests() {
        assertThat(pawn("a").seat).isZero();
        assertThat(pawn("b").seat).isEqualTo(1);
        assertThat(List.of(pawn("b").x, pawn("b").y)).containsExactly(PopEngine.W - 1, PopEngine.H - 1);
        at(PopEngine.ROUND_MS);
        // A dealt maze never puts a wall or a crate on a seat or beside it.
        assertThat(table.cells[cell(2, 0)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(0, 0)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(1, 0)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(0, 1)]).isEqualTo(PopEngine.FLOOR);
        assertThat(new String(table.cells)).contains("x").contains("#");
        assertThat(new String(table.cells).chars().filter(c -> c == PopEngine.CHEST)).hasSize(2);
    }

    @Test
    void aKernelPopsInACrossAfterItsFuse() {
        pawn("a").reach = 1;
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
    void aWallAndAChestStopTheWaterAndACrateStopsItAndBreaks() {
        pawn("a").reach = 3;
        table.cells[cell(6, 5)] = PopEngine.WALL;
        table.cells[cell(5, 6)] = PopEngine.CHEST;
        table.cells[cell(3, 5)] = PopEngine.CRATE;
        table.cells[cell(2, 5)] = PopEngine.CRATE;
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(poppedCells()).doesNotContain(cell(6, 5), cell(7, 5), cell(2, 5), cell(5, 6), cell(5, 7)).contains(cell(4, 5), cell(3, 5), cell(5, 2));
        assertThat(table.cells[cell(3, 5)]).isEqualTo(PopEngine.FLOOR);
        assertThat(table.cells[cell(2, 5)]).isEqualTo(PopEngine.CRATE);
        assertThat(table.cells[cell(6, 5)]).isEqualTo(PopEngine.WALL);
        assertThat(table.cells[cell(5, 6)]).isEqualTo(PopEngine.CHEST);
        // Breaking a crate is worth what it leaves behind, nothing by itself.
        assertThat(player("a").score).isZero();
    }

    @Test
    void aKernelReachedByWaterPopsAtOnceAndPassesItOn() {
        pawn("a").kernels = 3;
        pawn("a").reach = 1;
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
        assertThat(pawn("b").trapUntil).isPositive();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_TRAP);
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
        table.items.put(cell(5, 5), "STAR");
        put("a", 4, 5);
        put("b", 6, 5);
        assertThat(engine.move(room, player("a"), 5, 5, ZERO + t)).isTrue();
        assertThat(engine.move(room, player("b"), 5, 5, ZERO + t)).isTrue();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_STAR);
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
    void nobodyMovesOrDropsWhileTheNewMazeIsShownOrWhilePaused() {
        at(PopEngine.ROUND_MS + 100);
        assertThat(engine.move(room, player("a"), 1, 0, ZERO + t)).isFalse();
        assertThat(engine.drop(room, player("a"), ZERO + t)).isFalse();
        at(PopEngine.ROUND_MS + PLAY + 100);
        room.status = Status.PAUSED;
        assertThat(engine.move(room, player("a"), 1, 0, ZERO + t)).isFalse();
    }

    @Test
    void trappingARivalPaysAtOnceAndTheTrappedPlayerNeitherWalksNorDrops() {
        trapB();
        assertThat(pawn("b").trapUntil).isEqualTo(t + PopEngine.TRAP_MS);
        assertThat(pawn("b").up()).isFalse();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_TRAP);
        assertThat(pawn("a").catches).isEqualTo(1);
        assertThat(notes("trap")).containsExactly(1);
        assertThat(engine.move(room, player("b"), 5, 7, ZERO + t)).isFalse();
        assertThat(engine.drop(room, player("b"), ZERO + t)).isFalse();
        // More water on a bubble changes nothing.
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_TRAP);
    }

    @Test
    void aRightAnswerFreesTheTrappedPlayerWhereTheyAreAndPays() {
        trapB();
        int reach = pawn("b").reach;
        answer("b", true);
        assertThat(pawn("b").trapUntil).isZero();
        assertThat(pawn("b").up()).isTrue();
        assertThat(List.of(pawn("b").x, pawn("b").y)).containsExactly(5, 6);
        assertThat(pawn("b").reach).isEqualTo(reach);
        assertThat(player("b").score).isEqualTo(PopEngine.SCORE_RIGHT);
        assertThat(pawn("b").safeUntil).isEqualTo(t + PopEngine.SAFE_MS);
        assertThat(notes("free")).containsExactly(1);
    }

    @Test
    void aWrongAnswerSoaksThePlayerBackToTheirSeatOneLevelDown() {
        pawn("b").reach = 4;
        trapB();
        answer("b", false);
        assertThat(pawn("b").trapUntil).isZero();
        assertThat(pawn("b").downUntil).isEqualTo(t + PopEngine.SOAK_MS);
        assertThat(pawn("b").reach).isEqualTo(3);
        assertThat(List.of(pawn("b").x, pawn("b").y)).containsExactly(PopEngine.W - 1, PopEngine.H - 1);
        assertThat(player("b").score).isZero();
        assertThat(notes("soak")).containsExactly(1);
        assertThat(engine.move(room, player("b"), PopEngine.W - 2, PopEngine.H - 1, ZERO + t)).isFalse();
        at(t + PopEngine.SOAK_MS);
        assertThat(pawn("b").up()).isTrue();
        assertThat(engine.move(room, player("b"), PopEngine.W - 2, PopEngine.H - 1, ZERO + t)).isTrue();
    }

    @Test
    void noAnswerInTimeSoaksTooAndAPlayerAtTheirLowestLosesNothing() {
        trapB();
        at(t + PopEngine.TRAP_MS - 100);
        assertThat(pawn("b").trapUntil).isPositive();
        at(t + 100);
        assertThat(pawn("b").downUntil).isPositive();
        assertThat(pawn("b").reach).isEqualTo(PopEngine.START_REACH);
        assertThat(pawn("b").kernels).isEqualTo(1);
    }

    @Test
    void ownWaterTrapsTooAndPaysNobodyNorDoesAPlayerWhoNeverMoved() {
        put("a", 5, 5);
        engine.drop(room, player("a"), ZERO + t);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("a").trapUntil).isPositive();
        assertThat(player("a").score).isZero();
        // b never left the square they came on: no points for water on them.
        answer("a", true);
        pawn("b").x = 5;
        pawn("b").y = 6;
        pawn("b").moved = false;
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").trapUntil).isPositive();
        // And a's right answer in a bubble of their own water paid nothing either.
        assertThat(player("a").score).isZero();
    }

    @Test
    void walkingIntoWaterIsBeingTrappedAndTheSafeSecondsProtect() {
        put("a", 5, 5);
        put("b", 8, 5);
        pawn("a").reach = 1;
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        put("b", 7, 5);
        t += 100;
        assertThat(engine.move(room, player("b"), 6, 5, ZERO + t)).isTrue();
        assertThat(pawn("b").trapUntil).isPositive();
        answer("b", true);
        // Free again, and safe for a moment: the next water does nothing.
        put("a", 6, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").trapUntil).isZero();
    }

    @Test
    void bumpingAGoldenChestAsksAQuestionKeepsThePlayerSafeAndARightAnswerIsALevel() {
        table.cells[cell(5, 5)] = PopEngine.CHEST;
        put("b", 5, 6);
        assertThat(engine.move(room, player("b"), 5, 5, ZERO + t)).isTrue();
        assertThat(List.of(pawn("b").x, pawn("b").y)).containsExactly(5, 6);
        assertThat(pawn("b").chest).isEqualTo(cell(5, 5));
        assertThat(table.cells[cell(5, 5)]).isEqualTo(PopEngine.CHEST_SHUT);
        // A shut chest opens for nobody else.
        put("a", 5, 4);
        assertThat(engine.move(room, player("a"), 5, 5, ZERO + t)).isFalse();
        // Water does not reach a player who is answering at a chest.
        put("a", 5, 7);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").trapUntil).isZero();
        int kernels = pawn("b").kernels;
        answer("b", true);
        assertThat(pawn("b").chest).isEqualTo(-1);
        assertThat(pawn("b").kernels).isEqualTo(kernels + 1);
        assertThat(player("b").score).isEqualTo(PopEngine.SCORE_RIGHT);
        assertThat(table.events).anyMatch(e -> "n".equals(e.get("k")) && "chest".equals(e.get("what")) && "MORE".equals(e.get("item")));
    }

    @Test
    void aWrongAnswerAtAChestGivesNothingAndTheChestComesBackLater() {
        table.cells[cell(5, 5)] = PopEngine.CHEST;
        put("b", 5, 6);
        engine.move(room, player("b"), 5, 5, ZERO + t);
        long opened = t;
        answer("b", false);
        assertThat(pawn("b").chest).isEqualTo(-1);
        assertThat(pawn("b").up()).isTrue();
        assertThat(pawn("b").kernels).isEqualTo(1);
        assertThat(player("b").score).isZero();
        at(opened + PopEngine.CHEST_REST_MS - 100);
        assertThat(table.cells[cell(5, 5)]).isEqualTo(PopEngine.CHEST_SHUT);
        at(opened + PopEngine.CHEST_REST_MS);
        assertThat(table.cells[cell(5, 5)]).isEqualTo(PopEngine.CHEST);
        // Nobody answering: the player walks on after a while.
        engine.move(room, player("b"), 5, 5, ZERO + t);
        at(t + PopEngine.CHEST_ASK_MS);
        assertThat(pawn("b").up()).isTrue();
    }

    @Test
    void anAnswerWhileRunningAboutCountsForNothing() {
        answer("a", true);
        assertThat(player("a").score).isZero();
        assertThat(pawn("a").kernels).isEqualTo(1);
    }

    @Test
    void asARoundRunsOutBalloonsRainAndTheirWaterPaysNobody() {
        at(PopEngine.ROUND_MS - PopEngine.RAIN_MS - 100);
        assertThat(table.kernels).isEmpty();
        at(t + 200);
        assertThat(table.kernels).hasSize(1);
        assertThat(table.kernels.get(0).owner).isEmpty();
        int cell = table.kernels.get(0).cell;
        put("b", cell % PopEngine.W, cell / PopEngine.W);
        at(table.kernels.get(0).at);
        assertThat(pawn("b").trapUntil).isPositive();
        assertThat(player("a").score).isZero();
        assertThat(notes("trap")).contains(1);
    }

    @Test
    void aNewRoundDealsANewMazeResetsThePowersAndNamesTheBestOfTheLast() {
        pawn("a").reach = 4;
        trapB();
        answer("b", false);
        at(PopEngine.ROUND_MS);
        assertThat(table.round).isEqualTo(1);
        assertThat(table.best).isEqualTo("a");
        assertThat(table.fresh).isTrue();
        assertThat(pawn("a").reach).isEqualTo(PopEngine.START_REACH);
        assertThat(pawn("a").roundScore).isZero();
        assertThat(player("a").score).isEqualTo(PopEngine.SCORE_TRAP);
        assertThat(pawn("b").downUntil).isZero();
        assertThat(List.of(pawn("a").x, pawn("a").y)).containsExactly(0, 0);
        assertThat(engine.view(room, player("a"))).containsEntry("best", "a");
    }

    @Test
    void aPlayerWhoLostTheConnectionCannotBeTrappedAndALateOneGetsASeat() {
        room.connections.remove("b");
        at(t + 10);
        assertThat(pawn("b").away).isTrue();
        put("a", 5, 5);
        put("b", 5, 6);
        engine.drop(room, player("a"), ZERO + t);
        put("a", 0, 0);
        at(t + PopEngine.FUSE_MS);
        assertThat(pawn("b").trapUntil).isZero();
        assertThat(player("a").score).isZero();
        join("c");
        at(t + 10);
        assertThat(pawn("c").seat).isEqualTo(2);
        assertThat(table.fresh).isTrue();
    }

    @Test
    void everyMazeLeavesTheSeatsOpenAndEverySquareReachablePastItsChests() {
        for (int layout = 0; layout < PopMaze.LAYOUTS; layout++) {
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
                    if (x < 0 || y < 0 || x >= PopEngine.W || y >= PopEngine.H || seen[cell(x, y)] || shut(layout, x, y)) continue;
                    seen[cell(x, y)] = true;
                    queue.add(cell(x, y));
                }
            }
            int walls = 0;
            for (int i = 0; i < seen.length; i++) if (shut(layout, i % PopEngine.W, i / PopEngine.W)) walls++;
            // Every square that is not a wall or a chest can be walked to once the crates are gone.
            assertThat(open).as("layout " + layout).isEqualTo(seen.length - walls);
        }
    }

    @Test
    void aFirstBalloonDroppedAtASeatAlwaysLeavesASquareToRunTo() {
        for (int round = 0; round < 4 * PopMaze.LAYOUTS; round++) {
            char[] cells = new char[PopEngine.W * PopEngine.H];
            PopMaze.lay(cells, round, new Random(round));
            for (int[] seat : PopMaze.SEAT_SPOTS) {
                // The water of a balloon at the seat: its row and column up to the first wall, chest or crate.
                boolean[] wet = new boolean[cells.length];
                wet[cell(seat[0], seat[1])] = true;
                for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    for (int i = 1; i <= PopEngine.START_REACH; i++) {
                        int x = seat[0] + side[0] * i;
                        int y = seat[1] + side[1] * i;
                        if (x < 0 || y < 0 || x >= PopEngine.W || y >= PopEngine.H || cells[cell(x, y)] != PopEngine.FLOOR) break;
                        wet[cell(x, y)] = true;
                    }
                }
                // Four steps over free floor: well inside the fuse at the slowest pace.
                int[] steps = new int[cells.length];
                java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>(List.of(cell(seat[0], seat[1])));
                boolean dry = false;
                while (!queue.isEmpty() && !dry) {
                    int at = queue.poll();
                    for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int x = at % PopEngine.W + side[0];
                        int y = at / PopEngine.W + side[1];
                        if (x < 0 || y < 0 || x >= PopEngine.W || y >= PopEngine.H) continue;
                        int next = cell(x, y);
                        if (cells[next] != PopEngine.FLOOR || steps[next] > 0 || steps[at] >= 4) continue;
                        steps[next] = steps[at] + 1;
                        dry |= !wet[next];
                        queue.add(next);
                    }
                }
                assertThat(dry).as("round " + round + ", seat " + seat[0] + "," + seat[1]).isTrue();
            }
        }
    }

    private static boolean shut(int layout, int x, int y) {
        return PopMaze.wall(layout, x, y) || Arrays.stream(PopMaze.CHEST_SPOTS[layout]).anyMatch(spot -> spot[0] == x && spot[1] == y);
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
