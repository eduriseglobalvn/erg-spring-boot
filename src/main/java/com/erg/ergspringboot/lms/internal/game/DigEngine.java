package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the DIG game (Đảo Ẩn Số): every player digs a beach of their own, a grid of covered squares where some
 * hide a crab. A dug square shows how many of its eight neighbours hide one. Spades are earned by answering: a right
 * answer of an ordinary round ({@code round.request}) gives {@link #SPADES}, and a dig costs one however far it spreads.
 *
 * <p>The server keeps every beach. A player is only ever sent the squares already dug and their own flags: where the
 * crabs are never leaves the server, and they are only placed at the first dig of a beach, away from it, so that dig is
 * always safe. Nobody is ever out: a crab costs points and the player digs on.
 *
 * <p>{@code games/DIG.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing.
 */
final class DigEngine {

    static final String TYPE = "DIG";
    static final int SPADES = 3;
    static final int SAFE_POINTS = 10;
    static final int CRAB_POINTS = 50;
    static final int CLEAR_POINTS = 100;
    /** Side and crabs of the first beaches; later ones keep the last side and get {@link #MORE_CRABS} more each. */
    static final int[][] LEVELS = {{8, 8}, {10, 15}, {12, 24}};
    static final int MORE_CRABS = 2;
    static final int MOST_CRABS = 34;
    static final int COVERED = -1;
    static final int FLAG = -2;
    static final int CRAB = 9;

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Beach {
        public int level = 1;
        public int side;
        public int crabs;
        /** Where the crabs are, row by row; null until the first dig. Never part of a view. */
        public boolean[] hidden;
        /** Per square: {@link #COVERED}, {@link #FLAG}, 0 to 8 crabs around a dug square, or {@link #CRAB} dug up. */
        public int[] cells;
        public int spades = SPADES;
        /** Safe squares still covered; 0 once the beach is cleared. */
        public int left;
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
        return level <= last ? LEVELS[level - 1][1] : Math.min(MOST_CRABS, LEVELS[last - 1][1] + (level - last) * MORE_CRABS);
    }

    /** The player's beach; made on first use once the game runs. Null before that, and in other games. */
    Beach beach(Room room, Player p) {
        if (!TYPE.equals(room.gameType) || p == null || room.status == Status.LOBBY || room.status == Status.COUNTDOWN) return null;
        return room.dig.computeIfAbsent(p.userId, id -> {
            Beach first = fresh(1, SPADES);
            report(room, p, first);
            return first;
        });
    }

    private static Beach fresh(int level, int spades) {
        Beach b = new Beach();
        b.level = level;
        b.side = side(level);
        b.crabs = crabs(level);
        b.cells = new int[b.side * b.side];
        java.util.Arrays.fill(b.cells, COVERED);
        b.left = b.cells.length - b.crabs;
        b.spades = spades;
        return b;
    }

    /** A right answer brings spades. */
    void answered(Room room, Player p, boolean correct) {
        Beach b = beach(room, p);
        if (b != null && correct) b.spades += SPADES;
    }

    /** Digs one square for one spade; a square with no crab around spreads to its neighbours for free. */
    void open(Room room, Player p, int cell) {
        Beach b = playing(room, p);
        if (cell < 0 || cell >= b.cells.length) throw new GameException("BAD_CELL", "No such square");
        if (b.cells[cell] != COVERED || b.left == 0) return;
        if (b.spades <= 0) throw new GameException("NO_SPADES", "Answer a question to get spades");
        if (b.hidden == null) hide(b, cell);
        b.spades--;
        if (b.hidden[cell]) {
            b.cells[cell] = CRAB;
            p.score = Math.max(0, p.score - CRAB_POINTS);
            p.streak = 0;
        } else {
            int opened = spread(b, cell);
            p.score += opened * SAFE_POINTS;
            if (b.left == 0) p.score += CLEAR_POINTS * b.level;
        }
        report(room, p, b);
    }

    /** What the host's screens and the ranking read: the points, and the number of the beach where other games count lives. */
    private static void report(Room room, Player p, Beach b) {
        p.value = p.score;
        p.stage = b.level;
        p.lives = Math.min(9, b.level);
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** Puts a flag on a covered square or takes it off; costs nothing and changes no rule. */
    void flag(Room room, Player p, int cell) {
        Beach b = playing(room, p);
        if (cell < 0 || cell >= b.cells.length) throw new GameException("BAD_CELL", "No such square");
        if (b.cells[cell] == COVERED) b.cells[cell] = FLAG;
        else if (b.cells[cell] == FLAG) b.cells[cell] = COVERED;
        else return;
        room.stateDirty = true;
    }

    /** After a cleared beach: the next, harder one. The spades left over come along. */
    void next(Room room, Player p) {
        Beach b = playing(room, p);
        if (b.left > 0) return;
        Beach following = fresh(b.level + 1, b.spades);
        room.dig.put(p.userId, following);
        report(room, p, following);
    }

    private Beach playing(Room room, Player p) {
        Beach b = room.status == Status.RUNNING ? beach(room, p) : null;
        if (b == null) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        return b;
    }

    /** Places the crabs anywhere but on the first square dug and around it. */
    private void hide(Beach b, int first) {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < b.cells.length; i++) {
            boolean near = Math.abs(i % b.side - first % b.side) <= 1 && Math.abs(i / b.side - first / b.side) <= 1;
            if (!near) free.add(i);
        }
        Collections.shuffle(free, random);
        b.hidden = new boolean[b.cells.length];
        for (int i = 0; i < b.crabs; i++) b.hidden[free.get(i)] = true;
    }

    /** Uncovers a safe square and, from squares with no crab around, their neighbours. Returns how many were uncovered. */
    private static int spread(Beach b, int from) {
        int opened = 0;
        Deque<Integer> todo = new ArrayDeque<>(List.of(from));
        while (!todo.isEmpty()) {
            int cell = todo.pop();
            // A flag on a safe square is lifted by the spread, as it would only be in the way.
            if (b.cells[cell] != COVERED && b.cells[cell] != FLAG) continue;
            List<Integer> around = around(b, cell);
            int count = (int) around.stream().filter(i -> b.hidden[i]).count();
            b.cells[cell] = count;
            b.left--;
            opened++;
            if (count == 0) todo.addAll(around);
        }
        return opened;
    }

    private static List<Integer> around(Beach b, int cell) {
        List<Integer> around = new ArrayList<>(8);
        int x = cell % b.side;
        int y = cell / b.side;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < b.side && ny < b.side) around.add(ny * b.side + nx);
            }
        }
        return around;
    }

    /** What the player may know of their beach: never {@link Beach#hidden}. */
    static Map<String, Object> view(Beach b, Player p) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("level", b.level);
        view.put("side", b.side);
        view.put("crabs", b.crabs);
        view.put("cells", b.cells);
        view.put("spades", b.spades);
        view.put("left", b.left);
        view.put("score", p.score);
        return view;
    }
}
