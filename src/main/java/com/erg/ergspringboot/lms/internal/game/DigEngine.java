package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * Rules of the DIG game (Dò Mìn Ngược), a minesweeper turned around: the mines lie in the open and every other square
 * shows how many mines touch it. The player moves the mines, one at a time, to any free square until no square shows
 * more than 1. That is the whole rule.
 *
 * <p>Moving is free, so a board is played without interruption. Questions sit between the boards: a right answer of an
 * ordinary round ({@code round.request}) gives one key, and a key opens the next board or buys a hint. Nothing costs
 * points and nobody is ever out.
 *
 * <p>The server keeps every board and checks every move. Board {@code n} is the same for every player of a room, so the
 * class races on equal ground. Each board is made from a layout where every number is 1 ({@link Field#home}), so it can
 * always be finished; that layout never leaves the server except one mine at a time, as a hint.
 *
 * <p>{@code games/DIG.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing.
 */
final class DigEngine {

    static final String TYPE = "DIG";
    static final int BOARD_POINTS = 100;
    /** Added for a board finished in as few moves as it was shuffled with; each move more takes {@link #SLIP_POINTS} off. */
    static final int NEAT_POINTS = 50;
    static final int SLIP_POINTS = 10;
    static final int HOLE = -2;
    static final int FREE = -1;
    static final int MINE = 9;
    static final int LOCKED = 10;
    /** Per board: side, squares cut out in percent, mines, mines out of place, mines that cannot be moved. */
    static final int[][] BOARDS = {
        {4, 0, 2, 1, 0}, {5, 0, 3, 2, 0}, {5, 20, 3, 2, 0}, {6, 15, 4, 2, 1}, {6, 20, 5, 3, 1},
        {7, 20, 6, 3, 1}, {7, 25, 7, 4, 2}, {8, 20, 8, 4, 2}, {8, 25, 9, 5, 2},
    };
    private static final int TRIES = 80;

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Field {
        public int level = 1;
        public int side;
        /** Per square: {@link #HOLE}, {@link #FREE}, {@link #MINE} or {@link #LOCKED}. */
        public int[] cells;
        /** The layout the board was made from, where every number is 1. Never part of a view. */
        public boolean[] home;
        public int keys;
        public int moves;
        /** How many mines were out of place at the start: a board can be done in that many moves. */
        public int par;
        /** Squares that show 2 or more right now; 0 once the board is done. */
        public int wrong;
        /** The hint on screen, if any: move the mine at {@code hintFrom} to {@code hintTo}. */
        public int hintFrom = -1;
        public int hintTo = -1;
        /** What this board paid once done. */
        public int gained;
        /** Everything earned so far. */
        public int points;

        public boolean done() {
            return wrong == 0;
        }
    }

    /** The player's board; made on first use once the game runs. Null before that, and in other games. */
    Field field(Room room, Player p) {
        if (!TYPE.equals(room.gameType) || p == null || room.status == Status.LOBBY || room.status == Status.COUNTDOWN) return null;
        return room.dig.computeIfAbsent(p.userId, id -> {
            Field first = make(seed(room), 1);
            report(room, p, first);
            return first;
        });
    }

    /** One number per match: every player of the room gets the same boards, another match gets other ones. */
    private static long seed(Room room) {
        return Objects.hash(room.id, room.countdownEndsAt);
    }

    /** Board {@code level} of a match. The same seed and level always give the same board. */
    static Field make(long seed, int level) {
        int[] plan = BOARDS[Math.min(level, BOARDS.length) - 1];
        Random random = new Random(seed * 1_000_003L + level);
        // A board too tight for its mines gets one mine less, down to the two that always fit.
        for (int mines = plan[2]; mines >= 2; mines--) {
            for (int attempt = 0; attempt < TRIES; attempt++) {
                Field f = shuffle(random, plan[0], plan[1], mines, plan[3], Math.min(plan[4], mines - 1));
                if (f != null) {
                    f.level = level;
                    if (level == 1) point(f);
                    return f;
                }
            }
        }
        throw new IllegalStateException("No DIG board for level " + level);
    }

    /** One try at a board: cut the holes, lay a finished layout, lock some mines, move others away. Null when it fails. */
    private static Field shuffle(Random random, int side, int holesPercent, int mines, int away, int locked) {
        int size = side * side;
        Field f = new Field();
        f.side = side;
        f.cells = new int[size];
        Arrays.fill(f.cells, FREE);
        List<Integer> order = new ArrayList<>(size);
        for (int i = 0; i < size; i++) order.add(i);

        Collections.shuffle(order, random);
        int holes = size * holesPercent / 100;
        for (int cell : order) {
            if (holes == 0) break;
            f.cells[cell] = HOLE;
            if (connected(f)) holes--;
            else f.cells[cell] = FREE;
        }

        Collections.shuffle(order, random);
        List<Integer> homes = new ArrayList<>(mines);
        for (int cell : order) {
            if (homes.size() == mines) break;
            if (f.cells[cell] != FREE) continue;
            f.cells[cell] = MINE;
            if (wrong(f) == 0) homes.add(cell);
            else f.cells[cell] = FREE;
        }
        if (homes.size() < mines) return null;
        f.home = new boolean[size];
        for (int cell : homes) f.home[cell] = true;

        for (int i = 0; i < locked; i++) f.cells[homes.get(i)] = LOCKED;
        f.par = Math.max(1, Math.min(away, mines - locked));
        for (int i = locked; i < locked + f.par; i++) {
            List<Integer> elsewhere = new ArrayList<>();
            for (int cell = 0; cell < size; cell++) if (f.cells[cell] == FREE && !f.home[cell]) elsewhere.add(cell);
            if (elsewhere.isEmpty()) return null;
            f.cells[homes.get(i)] = FREE;
            f.cells[elsewhere.get(random.nextInt(elsewhere.size()))] = MINE;
        }
        f.wrong = wrong(f);
        // Not a board that is already done, and one meant for several moves is not done in one.
        return f.wrong == 0 || f.par >= 2 && oneMoveFinishes(f) ? null : f;
    }

    /** A right answer brings a key. */
    void answered(Room room, Player p, boolean correct) {
        Field f = field(room, p);
        if (f == null) return;
        if (correct) f.keys++;
        report(room, p, f);
    }

    /** Moves one mine to a free square. Free of charge: only the count of moves goes up. */
    void move(Room room, Player p, int from, int to) {
        Field f = playing(room, p);
        int size = f.cells.length;
        if (from < 0 || from >= size || to < 0 || to >= size || f.cells[from] != MINE || f.cells[to] != FREE) {
            throw new GameException("BAD_MOVE", "A mine that is not locked moves to a free square");
        }
        if (f.done()) return;
        f.cells[from] = FREE;
        f.cells[to] = MINE;
        f.moves++;
        f.wrong = wrong(f);
        f.hintFrom = f.hintTo = -1;
        if (f.done()) {
            f.gained = BOARD_POINTS + Math.max(0, NEAT_POINTS - SLIP_POINTS * Math.max(0, f.moves - f.par));
            f.points += f.gained;
        } else if (f.level == 1) {
            // The first board teaches the game: it always shows what to do next.
            point(f);
        }
        report(room, p, f);
    }

    /** Shows one move that brings the board closer to done, for a key. A hint already on screen costs nothing more. */
    void hint(Room room, Player p) {
        Field f = playing(room, p);
        if (f.done() || f.hintFrom >= 0) return;
        if (f.keys <= 0) throw new GameException("NO_KEYS", "Answer a question to get a key");
        f.keys--;
        point(f);
        room.stateDirty = true;
    }

    /** After a finished board: a key opens the next one. The keys left over and the points come along. */
    void next(Room room, Player p) {
        Field f = playing(room, p);
        if (!f.done()) return;
        if (f.keys <= 0) throw new GameException("NO_KEYS", "Answer a question to get a key");
        Field following = make(seed(room), f.level + 1);
        following.keys = f.keys - 1;
        following.points = f.points;
        room.dig.put(p.userId, following);
        report(room, p, following);
    }

    private Field playing(Room room, Player p) {
        Field f = room.status == Status.RUNNING ? field(room, p) : null;
        if (f == null) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        return f;
    }

    /** What the host's screens and the ranking read: the points, and the number of the board where other games count lives. */
    private static void report(Room room, Player p, Field f) {
        p.score = f.points;
        p.value = p.score;
        p.stage = f.level;
        p.lives = Math.min(9, f.level);
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** Points at a mine that is not where the board was made from, and at a square of that layout still free. */
    private static void point(Field f) {
        f.hintFrom = f.hintTo = -1;
        for (int cell = 0; cell < f.cells.length; cell++) {
            if (f.hintFrom < 0 && f.cells[cell] == MINE && !f.home[cell]) f.hintFrom = cell;
            if (f.hintTo < 0 && f.cells[cell] == FREE && f.home[cell]) f.hintTo = cell;
        }
    }

    /** How many squares show 2 or more. */
    static int wrong(Field f) {
        int wrong = 0;
        for (int cell = 0; cell < f.cells.length; cell++) if (f.cells[cell] == FREE && around(f, cell) >= 2) wrong++;
        return wrong;
    }

    /** How many of the eight squares around one hold a mine. */
    static int around(Field f, int cell) {
        int count = 0;
        int x = cell % f.side;
        int y = cell / f.side;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < f.side && ny < f.side && f.cells[ny * f.side + nx] >= MINE) count++;
            }
        }
        return count;
    }

    private static boolean oneMoveFinishes(Field f) {
        for (int from = 0; from < f.cells.length; from++) {
            if (f.cells[from] != MINE) continue;
            for (int to = 0; to < f.cells.length; to++) {
                if (f.cells[to] != FREE) continue;
                f.cells[from] = FREE;
                f.cells[to] = MINE;
                boolean finished = wrong(f) == 0;
                f.cells[to] = FREE;
                f.cells[from] = MINE;
                if (finished) return true;
            }
        }
        return false;
    }

    /** Whether the squares that are not cut out hang together side by side, so the board is one piece. */
    static boolean connected(Field f) {
        int squares = 0;
        int start = -1;
        for (int cell = 0; cell < f.cells.length; cell++) {
            if (f.cells[cell] == HOLE) continue;
            squares++;
            start = cell;
        }
        if (start < 0) return false;
        boolean[] seen = new boolean[f.cells.length];
        Deque<Integer> todo = new ArrayDeque<>(List.of(start));
        seen[start] = true;
        int reached = 0;
        while (!todo.isEmpty()) {
            int cell = todo.pop();
            reached++;
            int x = cell % f.side;
            int y = cell / f.side;
            for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = x + step[0];
                int ny = y + step[1];
                if (nx < 0 || ny < 0 || nx >= f.side || ny >= f.side) continue;
                int next = ny * f.side + nx;
                if (seen[next] || f.cells[next] == HOLE) continue;
                seen[next] = true;
                todo.push(next);
            }
        }
        return reached == squares;
    }

    /** What the player sees of their board. Never {@link Field#home}: only the one move of a hint. */
    static Map<String, Object> view(Field f) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("level", f.level);
        view.put("side", f.side);
        view.put("cells", f.cells);
        view.put("keys", f.keys);
        view.put("moves", f.moves);
        view.put("par", f.par);
        view.put("wrong", f.wrong);
        view.put("done", f.done());
        view.put("gained", f.gained);
        view.put("score", f.points);
        view.put("hint", f.hintFrom < 0 ? null : new int[] {f.hintFrom, f.hintTo});
        return view;
    }
}
