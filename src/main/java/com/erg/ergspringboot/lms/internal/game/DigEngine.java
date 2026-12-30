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
import java.util.Objects;
import java.util.Optional;
import java.util.Random;

/**
 * Rules of the DIG game (Vượt Bãi Mìn), a race across a minefield. Every player walks a character, one square at a
 * time, from the near shore to the treasure chest on the far side. The mines are hidden; a square the player has stood
 * on shows how many mines touch it, as in minesweeper. Stepping on a mine blows the player back to the last camp, a row
 * without mines. That is the whole game: read the numbers, or be thrown back.
 *
 * <p>Questions come after a blast and whenever the player asks for one: a right answer of an ordinary round
 * ({@code round.request}) gives one scan, which shows everything two squares around the player. Nothing takes points
 * away and nobody is ever out.
 *
 * <p>The server keeps every field and checks every step; where the mines lie never leaves it. Field {@code n} is the
 * same for every player of a room, so the class races on equal ground, and the first ones to the chest are paid more.
 * A way without mines always leads to the chest.
 *
 * <p>{@code games/DIG.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing.
 */
final class DigEngine {

    static final String TYPE = "DIG";
    static final int CHEST_POINTS = 100;
    /** Added for the first, second and third player of the room to open the chest of a field; later ones get the last. */
    static final int[] PLACE_POINTS = {50, 30, 20, 10};
    /** Added for a field crossed without a blast; each blast takes {@link #BLAST_POINTS} off it. */
    static final int CLEAN_POINTS = 30;
    static final int BLAST_POINTS = 10;
    /** Paid for every row reached for the first time, so a player who never sees a chest still scores. */
    static final int ROW_POINTS = 5;
    static final int HIDDEN = -1;
    static final int MINE = 9;
    /** Counted from the near shore, every row at a multiple of this is a camp: no mines, and where a blast throws back to. */
    static final int CAMP_EVERY = 4;
    /** A scan shows every square this many steps around the player, corners included. */
    static final int SCAN_REACH = 2;
    /** Where everybody stands goes out this often at most: one message for the room, not one per step. */
    static final long CROWD_EVERY_MS = 300;
    /** Per field: columns, rows, mines per hundred squares outside the camps. The last one repeats. */
    static final int[][] FIELDS = {{6, 9, 18}, {7, 9, 20}, {7, 13, 21}, {8, 13, 22}, {9, 13, 24}, {9, 17, 25}};

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Field {
        public int level = 1;
        public int cols;
        public int rows;
        /** Where the mines lie. Never part of a view. */
        public boolean[] mines;
        /** Squares the player knows: stood on, opened around a zero, scanned, or blown up on. */
        public boolean[] seen;
        public int at;
        /** The square of the last camp the player stood in. */
        public int camp;
        public int scans;
        /** Scans used on this field: the screen sweeps when it grows. */
        public int used;
        public int blasts;
        /** The square of the last blast; -1 for none. */
        public int blast = -1;
        /** Rows from the near shore the player has reached. */
        public int reach;
        public boolean done;
        /** Which player of the room this one was to open the chest; 0 before that. */
        public int place;
        /** What the chest of this field paid. */
        public int gained;
        /** Everything earned so far. */
        public int points;
    }

    /** The player's field; made on first use once the game runs. Null before that, and in other games. */
    Field field(Room room, Player p) {
        if (!TYPE.equals(room.gameType) || p == null || room.status == Status.LOBBY || room.status == Status.COUNTDOWN) return null;
        return room.dig.computeIfAbsent(p.userId, id -> {
            Field first = make(seed(room), 1);
            report(room, p, first);
            return first;
        });
    }

    /** One number per match: every player of the room gets the same fields, another match gets other ones. */
    private static long seed(Room room) {
        return Objects.hash(room.id, room.countdownEndsAt);
    }

    /** Field {@code level} of a match. The same seed and level always give the same field. */
    static Field make(long seed, int level) {
        int[] plan = FIELDS[Math.min(level, FIELDS.length) - 1];
        Random random = new Random(seed * 1_000_003L + level);
        Field f = new Field();
        f.level = level;
        f.cols = plan[0];
        f.rows = plan[1];
        int size = f.cols * f.rows;
        f.mines = new boolean[size];
        f.seen = new boolean[size];

        // A way from shore to chest that never holds a mine: up one row at a time, wandering sideways in between.
        boolean[] way = new boolean[size];
        int x = random.nextInt(f.cols);
        for (int y = f.rows - 1; y >= 0; y--) {
            int to = Math.clamp(x + random.nextInt(5) - 2, 0, f.cols - 1);
            for (int step = Math.min(x, to); step <= Math.max(x, to); step++) way[y * f.cols + step] = true;
            x = to;
        }
        // The same number of mines for every field of a level: a share of the squares off the way and outside the camps.
        List<Integer> open = new ArrayList<>();
        for (int cell = 0; cell < size; cell++) if (!way[cell] && !camp(f, cell / f.cols)) open.add(cell);
        Collections.shuffle(open, random);
        for (int cell : open.subList(0, Math.min(open.size(), Math.max(2, (open.size() * plan[2] + 99) / 100)))) f.mines[cell] = true;

        f.at = f.camp = (f.rows - 1) * f.cols + f.cols / 2;
        // The shore is known from the start: its numbers are the first clues.
        for (int col = 0; col < f.cols; col++) f.seen[(f.rows - 1) * f.cols + col] = true;
        return f;
    }

    /** Whether a row is a camp: the shore, every {@link #CAMP_EVERY}th row from it, and the row of the chest. */
    static boolean camp(Field f, int row) {
        return row == 0 || (f.rows - 1 - row) % CAMP_EVERY == 0;
    }

    /** A right answer brings a scan. */
    void answered(Room room, Player p, boolean correct) {
        Field f = field(room, p);
        if (f == null) return;
        if (correct) f.scans++;
        report(room, p, f);
    }

    /** One step to a square next to the player. A mine there blows the player back to the last camp. */
    void step(Room room, Player p, int to) {
        Field f = playing(room, p);
        int size = f.mines.length;
        if (to < 0 || to >= size || Math.abs(to % f.cols - f.at % f.cols) + Math.abs(to / f.cols - f.at / f.cols) != 1) {
            throw new GameException("BAD_MOVE", "A step goes to a square next to the player");
        }
        // Nobody walks into a mine they already know of, and a field that is done stands still.
        if (f.done || f.seen[to] && f.mines[to]) return;
        if (f.mines[to]) {
            f.seen[to] = true;
            f.blasts++;
            f.blast = to;
            f.at = f.camp;
            report(room, p, f);
            return;
        }
        f.at = to;
        open(f, to);
        int row = to / f.cols;
        int reached = f.rows - 1 - row;
        if (reached > f.reach) {
            f.points += ROW_POINTS * (reached - f.reach);
            f.reach = reached;
        }
        if (camp(f, row)) f.camp = to;
        if (row == 0) {
            f.done = true;
            f.place = 1 + (int) room.dig.values().stream()
                    .filter(other -> other != f && (other.level > f.level || other.level == f.level && other.done)).count();
            f.gained = CHEST_POINTS + PLACE_POINTS[Math.min(f.place, PLACE_POINTS.length) - 1] + Math.max(0, CLEAN_POINTS - BLAST_POINTS * f.blasts);
            f.points += f.gained;
        }
        report(room, p, f);
    }

    /** Shows every square {@link #SCAN_REACH} steps around the player, mines included, for one scan. */
    void scan(Room room, Player p) {
        Field f = playing(room, p);
        if (f.done) return;
        if (f.scans <= 0) throw new GameException("NO_SCANS", "Answer a question to get a scan");
        f.scans--;
        f.used++;
        int x = f.at % f.cols;
        int y = f.at / f.cols;
        for (int ny = Math.max(0, y - SCAN_REACH); ny <= Math.min(f.rows - 1, y + SCAN_REACH); ny++) {
            for (int nx = Math.max(0, x - SCAN_REACH); nx <= Math.min(f.cols - 1, x + SCAN_REACH); nx++) {
                f.seen[ny * f.cols + nx] = true;
            }
        }
        report(room, p, f);
    }

    /** After the chest: the next field. The scans left over and the points come along. */
    void next(Room room, Player p) {
        Field f = playing(room, p);
        if (!f.done) return;
        Field following = make(seed(room), f.level + 1);
        following.scans = f.scans;
        following.points = f.points;
        room.dig.put(p.userId, following);
        report(room, p, following);
    }

    private Field playing(Room room, Player p) {
        Field f = room.status == Status.RUNNING ? field(room, p) : null;
        if (f == null) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        return f;
    }

    /** What the host's screens and the ranking read: the points, and the number of the field where other games count lives. */
    private static void report(Room room, Player p, Field f) {
        p.score = f.points;
        p.value = p.score;
        p.stage = f.level;
        p.lives = Math.min(9, f.level);
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
        room.digCrowdDirty = true;
    }

    /**
     * Makes a square without a mine known; when it touches no mine, the eight around it too. No further than that: the
     * field opens as far as the player walks, so the far side stays a risk.
     */
    private static void open(Field f, int cell) {
        f.seen[cell] = true;
        if (around(f, cell) > 0) return;
        int x = cell % f.cols;
        int y = cell / f.cols;
        for (int ny = Math.max(0, y - 1); ny <= Math.min(f.rows - 1, y + 1); ny++) {
            for (int nx = Math.max(0, x - 1); nx <= Math.min(f.cols - 1, x + 1); nx++) f.seen[ny * f.cols + nx] = true;
        }
    }

    /** How many of the eight squares around one hold a mine. */
    static int around(Field f, int cell) {
        int count = 0;
        int x = cell % f.cols;
        int y = cell / f.cols;
        for (int ny = Math.max(0, y - 1); ny <= Math.min(f.rows - 1, y + 1); ny++) {
            for (int nx = Math.max(0, x - 1); nx <= Math.min(f.cols - 1, x + 1); nx++) {
                if (f.mines[ny * f.cols + nx]) count++;
            }
        }
        return count;
    }

    /** What the player sees of their field. Never {@link Field#mines}: only the squares they know. */
    static Map<String, Object> view(Field f) {
        int[] cells = new int[f.mines.length];
        for (int cell = 0; cell < cells.length; cell++) cells[cell] = !f.seen[cell] ? HIDDEN : f.mines[cell] ? MINE : around(f, cell);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("level", f.level);
        view.put("cols", f.cols);
        view.put("rows", f.rows);
        view.put("cells", cells);
        view.put("at", f.at);
        view.put("campEvery", CAMP_EVERY);
        view.put("scans", f.scans);
        view.put("used", f.used);
        view.put("blasts", f.blasts);
        view.put("blast", f.blast);
        view.put("done", f.done);
        view.put("place", f.place);
        view.put("gained", f.gained);
        view.put("score", f.points);
        return view;
    }

    /** Where everybody stands, when somebody has moved since it last went out and that is long enough ago; empty otherwise. */
    Optional<List<Map<String, Object>>> crowdDue(Room room, long now) {
        if (!room.digCrowdDirty || now - room.lastDigCrowdAt < CROWD_EVERY_MS) return Optional.empty();
        room.digCrowdDirty = false;
        room.lastDigCrowdAt = now;
        return Optional.of(crowd(room));
    }

    /** Where everybody stands, for everybody: the others show as runners on the same field. */
    static List<Map<String, Object>> crowd(Room room) {
        List<Map<String, Object>> rows = new ArrayList<>();
        room.dig.forEach((userId, f) -> {
            Player p = room.players.get(userId);
            if (p != null) rows.add(Map.of("playerId", userId, "displayName", p.displayName, "level", f.level, "at", f.at));
        });
        return rows;
    }
}
