package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the DIG game (Đảo Ẩn Số): every player has a beach of their own, a grid where some squares carry a number
 * and a few crabs sit in the open. A number wants that many crabs on the eight squares around it. The player moves the
 * crabs, one at a time, to any free square of plain sand until every number is met. Moves are earned by answering: a
 * right answer of an ordinary round ({@code round.request}) gives {@link #MOVES}, and moving a crab costs one. Nobody
 * starts with moves: the first question comes before the first crab.
 *
 * <p>The server keeps every beach and checks every move. Each beach is made from a layout that meets all its numbers
 * ({@link Beach#home}), so it can always be finished; that layout never leaves the server, and any other layout that
 * meets the numbers wins as well. Nothing here costs points and nobody is ever out.
 *
 * <p>{@code games/DIG.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing.
 */
final class DigEngine {

    static final String TYPE = "DIG";
    static final int START_MOVES = 0;
    static final int MOVES = 3;
    static final int MATCH_POINTS = 10;
    static final int CLEAR_POINTS = 100;
    /** Side and crabs of the first beaches; later ones keep the last side and get one more crab each. */
    static final int[][] LEVELS = {{5, 3}, {6, 4}, {7, 6}, {8, 8}};
    static final int MOST_CRABS = 12;
    static final int SAND = -1;
    static final int CRAB = 9;

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Beach {
        public int level = 1;
        public int side;
        /** Per square: {@link #SAND}, or the number of crabs this square wants around it. Crabs never sit on a number. */
        public int[] want;
        /** Where the crabs are now. */
        public boolean[] crab;
        /** One layout that meets every number. Never part of a view. */
        public boolean[] home;
        public int moves = START_MOVES;
        /** Numbers met right now, and how many there are. */
        public int matched;
        public int numbers;
        /** Points brought from the beaches before this one. */
        public int banked;

        public boolean done() {
            return matched == numbers;
        }
    }

    private final RandomGenerator random;

    DigEngine(RandomGenerator random) {
        this.random = random;
    }

    static int side(int level) {
        return LEVELS[Math.min(level, LEVELS.length) - 1][0];
    }

    static int crabs(int level) {
        int last = LEVELS.length;
        return level <= last ? LEVELS[level - 1][1] : Math.min(MOST_CRABS, LEVELS[last - 1][1] + level - last);
    }

    /** The player's beach; made on first use once the game runs. Null before that, and in other games. */
    Beach beach(Room room, Player p) {
        if (!TYPE.equals(room.gameType) || p == null || room.status == Status.LOBBY || room.status == Status.COUNTDOWN) return null;
        return room.dig.computeIfAbsent(p.userId, id -> {
            Beach first = fresh(1, START_MOVES, 0);
            report(room, p, first);
            return first;
        });
    }

    private Beach fresh(int level, int moves, int banked) {
        Beach b = new Beach();
        b.level = level;
        b.side = side(level);
        b.moves = moves;
        b.banked = banked;
        int size = b.side * b.side;
        int crabs = crabs(level);
        do {
            b.home = scatter(size, crabs, i -> true);
            b.want = new int[size];
            b.numbers = 0;
            for (int i = 0; i < size; i++) {
                int around = b.home[i] ? 0 : count(b, b.home, i);
                // Two numbers in three are shown: enough to reason from, with room left to put the crabs down.
                b.want[i] = around > 0 && random.nextInt(3) > 0 ? around : SAND;
                if (b.want[i] != SAND) b.numbers++;
            }
            b.crab = scatter(size, crabs, i -> b.want[i] == SAND);
            b.matched = matched(b);
        // A beach starts well off: at most half of its numbers met.
        } while (b.numbers < crabs || b.matched * 2 > b.numbers);
        return b;
    }

    private boolean[] scatter(int size, int crabs, java.util.function.IntPredicate allowed) {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < size; i++) if (allowed.test(i)) free.add(i);
        Collections.shuffle(free, random);
        boolean[] at = new boolean[size];
        for (int i = 0; i < crabs; i++) at[free.get(i)] = true;
        return at;
    }

    /** A right answer brings moves. */
    void answered(Room room, Player p, boolean correct) {
        Beach b = beach(room, p);
        if (b == null) return;
        if (correct) b.moves += MOVES;
        report(room, p, b);
    }

    /** Moves one crab to a free square of plain sand, for one move. */
    void move(Room room, Player p, int from, int to) {
        Beach b = playing(room, p);
        int size = b.crab.length;
        if (from < 0 || from >= size || to < 0 || to >= size || !b.crab[from] || b.crab[to] || b.want[to] != SAND) {
            throw new GameException("BAD_MOVE", "A crab moves to a free square of sand");
        }
        if (b.done()) return;
        if (b.moves <= 0) throw new GameException("NO_MOVES", "Answer a question to get moves");
        b.moves--;
        b.crab[from] = false;
        b.crab[to] = true;
        b.matched = matched(b);
        report(room, p, b);
    }

    /** What the host's screens and the ranking read: the points, and the number of the beach where other games count lives. */
    private static void report(Room room, Player p, Beach b) {
        p.score = b.banked + b.matched * MATCH_POINTS + (b.done() ? CLEAR_POINTS * b.level : 0);
        p.value = p.score;
        p.stage = b.level;
        p.lives = Math.min(9, b.level);
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** After a finished beach: the next, harder one. The moves left over and the points come along. */
    void next(Room room, Player p) {
        Beach b = playing(room, p);
        if (!b.done()) return;
        Beach following = fresh(b.level + 1, b.moves, p.score);
        room.dig.put(p.userId, following);
        report(room, p, following);
    }

    private Beach playing(Room room, Player p) {
        Beach b = room.status == Status.RUNNING ? beach(room, p) : null;
        if (b == null) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        return b;
    }

    private static int matched(Beach b) {
        int matched = 0;
        for (int i = 0; i < b.want.length; i++) if (b.want[i] != SAND && count(b, b.crab, i) == b.want[i]) matched++;
        return matched;
    }

    /** How many of the eight squares around one hold a crab of the given layout. */
    private static int count(Beach b, boolean[] crabs, int cell) {
        int count = 0;
        int x = cell % b.side;
        int y = cell / b.side;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < b.side && ny < b.side && crabs[ny * b.side + nx]) count++;
            }
        }
        return count;
    }

    /** What the player sees of their beach: per square a crab, plain sand or the number wanted. Never {@link Beach#home}. */
    static Map<String, Object> view(Beach b, Player p) {
        int[] cells = b.want.clone();
        for (int i = 0; i < cells.length; i++) if (b.crab[i]) cells[i] = CRAB;
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("level", b.level);
        view.put("side", b.side);
        view.put("cells", cells);
        view.put("moves", b.moves);
        view.put("matched", b.matched);
        view.put("numbers", b.numbers);
        view.put("done", b.done());
        view.put("score", p.score);
        return view;
    }
}
