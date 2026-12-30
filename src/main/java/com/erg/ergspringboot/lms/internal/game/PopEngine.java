package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of Đại Chiến Bóng Nước (POP): every group of a room is a table with its own maze. A player drops water
 * balloons (a "kernel" in this code and on the wire) that burst in a cross of water. Crates break and may leave
 * something behind; a player in the water is trapped in a bubble and has to answer a question: right and they are
 * free on the spot, wrong (or no answer in time) and they are soaked, back at their seat one level down. Whoever
 * trapped them is paid at once. A golden chest asks a question to the player who bumps into it and pays a level for
 * a right answer. In the last seconds of a round balloons rain on the maze.
 *
 * <p>The server keeps everything that decides a result: the maze, the kernels (when they are dropped, when they pop,
 * which squares they reach), the things lying on the floor, who is trapped and the score. A client only says "one
 * step to this square" and "drop here"; a step is checked (next square, free, not faster than the player's speed).
 *
 * <p>A match is a chain of rounds, each a short look at the new maze ({@link #INTRO_MS}) followed by play
 * ({@link #PLAY_MS}). Questions are never asked while a player is running: only in a bubble and at a chest. The
 * answers themselves go through {@link GameEngine}; this class only watches {@code Player.answered} and
 * {@code Player.correct} grow.
 *
 * <p>All times are on the room's game clock ({@code now - room.clockZero}), which stands still while the host pauses.
 * No I/O; the caller holds the room lock.
 */
public final class PopEngine {

    public static final String TYPE = "POP";

    static final int W = 13;
    static final int H = 11;
    /** Nobody moves while the new maze is shown. */
    static final int INTRO_MS = 5_000;
    static final int PLAY_MS = 85_000;
    static final int ROUND_MS = INTRO_MS + PLAY_MS;
    /** The end of a round, when balloons nobody dropped fall on the maze. */
    static final int RAIN_MS = 15_000;
    static final int RAIN_EVERY_MS = 700;
    static final int RAIN_REACH = 2;
    static final int FUSE_MS = 2_000;
    /** How long the water stays on a square; walking into it is being trapped. */
    static final int BLAST_MS = 500;
    /** Time to answer in a bubble; after it the player is soaked. */
    static final int TRAP_MS = 30_000;
    /** A soaked player sits at their seat this long. */
    static final int SOAK_MS = 3_000;
    static final int SAFE_MS = 3_000;
    /** Time to answer at a chest, safe from water; and how long an opened chest stays shut. */
    static final int CHEST_ASK_MS = 30_000;
    static final int CHEST_REST_MS = 15_000;
    /** Milliseconds a step takes, by speed level. */
    static final int[] STEP_MS = {200, 170, 145, 125};
    /** Steps a player may be ahead of the clock: covers the jitter of a network, gives a cheat nothing more. */
    static final double STEP_BURST = 2;
    /** The server's clock allows steps a tenth faster than the client takes them. */
    static final double STEP_SLACK = 0.9;
    static final int START_REACH = 2;
    static final int MAX_KERNELS = 5;
    static final int MAX_REACH = 6;
    static final int SEATS = 6;

    static final int SCORE_STAR = 10;
    static final int SCORE_RIGHT = 30;
    static final int SCORE_TRAP = 50;

    static final char FLOOR = '.';
    static final char WALL = '#';
    static final char CRATE = 'x';
    /** A golden chest: bumping into it asks a question. */
    static final char CHEST = 'q';
    /** A chest that was opened a moment ago. */
    static final char CHEST_SHUT = 'o';

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static final class Pawn {
        String id;
        int seat;
        int x;
        int y;
        int kernels = 1;
        int reach = START_REACH;
        int speed;
        /** Kernels of this player lying on the board. */
        int out;
        /** Game time at which the bubble bursts and soaks the player; 0 while not trapped. */
        long trapUntil;
        /** Game time at which a soaked player is back; 0 while on the board. */
        long downUntil;
        long safeUntil;
        /** The chest the player is answering at, -1 for none. */
        int chest = -1;
        long chestUntil;
        double steps = STEP_BURST;
        long stepAt;
        int seenCorrect;
        int seenAnswered;
        /** Since coming on the board: trapping a player who never moved pays nothing. */
        boolean moved;
        /** In a bubble of a rival who was paid for it: only then a right answer pays too (no points for trapping oneself). */
        boolean owed;
        boolean away;
        int catches;
        int roundScore;
        /** "species:level" of the PET the player is drawn as; looks only. */
        String look = "";

        /** Free to walk and drop: not in a bubble, not soaked, not at a chest, online. */
        boolean up() {
            return downUntil == 0 && trapUntil == 0 && chest < 0 && !away;
        }
    }

    static final class Kernel {
        int id;
        int cell;
        /** "" for a balloon of the rain. */
        String owner;
        int reach;
        long at;
    }

    record Blast(long until, String owner) { }

    /** One group's maze. Not saved with the room: after a restart the next round deals a new one. */
    public static final class Table {
        final int no;
        int round = -1;
        char[] cells = new char[W * H];
        final Map<String, Pawn> pawns = new LinkedHashMap<>();
        final List<Kernel> kernels = new ArrayList<>();
        final Map<Integer, String> items = new LinkedHashMap<>();
        final Map<Integer, Blast> blasts = new HashMap<>();
        /** Opened chests and the game time they come back. */
        final Map<Integer, Long> shut = new HashMap<>();
        long rainAt;
        /** Who had the most points of the round before this one; "" for nobody. */
        String best = "";
        int nextId;
        /** What happened since the last message to the table, in order. */
        public List<Map<String, Object>> events = new ArrayList<>();
        /** The table changed as a whole: everybody gets the full picture. */
        public boolean fresh;

        Table(int no) {
            this.no = no;
        }

        public Iterable<String> members() {
            return pawns.keySet();
        }
    }

    private final RandomGenerator random;

    public PopEngine(RandomGenerator random) {
        this.random = random;
    }

    // ---- clock ----------------------------------------------------------------------------------------------

    static long clock(Room room, long now) {
        return now - room.clockZero;
    }

    static boolean playing(long t) {
        return t % ROUND_MS >= INTRO_MS;
    }

    static boolean solid(char cell) {
        return cell == WALL || cell == CHEST || cell == CHEST_SHUT;
    }

    // ---- time-driven ----------------------------------------------------------------------------------------

    /** Seats newcomers, deals a maze per round, settles answers, pops kernels, soaks who ran out of time, lets it rain. */
    public void advance(Room room, long now) {
        if (!TYPE.equals(room.gameType) || room.status != Status.RUNNING) return;
        long t = clock(room, now);
        int round = (int) (t / ROUND_MS);
        boolean play = playing(t);
        for (Player p : room.players.values()) {
            if (p.team == 0) continue;
            Table table = room.pop.computeIfAbsent(p.team, Table::new);
            boolean online = room.connections.containsKey(p.userId);
            Pawn pawn = table.pawns.get(p.userId);
            if (pawn == null) {
                if (!online) continue;
                pawn = seat(table, p);
                table.fresh = true;
            }
            if (pawn.away == online) {
                pawn.away = !online;
                pawn.safeUntil = t + SAFE_MS;
                changed(room, table, pawn);
            }
        }
        for (Table table : room.pop.values()) {
            if (table.round != round) deal(room, table, round);
            for (Pawn pawn : table.pawns.values()) settle(room, table, pawn, t);
            if (!play) continue;
            for (Kernel due = due(table, t); due != null; due = due(table, t)) burst(room, table, due, t);
            table.blasts.values().removeIf(blast -> blast.until() <= t);
            table.shut.entrySet().removeIf(chest -> {
                if (chest.getValue() > t) return false;
                table.cells[chest.getKey()] = CHEST;
                table.events.add(Map.of("k", "c", "cell", chest.getKey(), "v", String.valueOf(CHEST)));
                return true;
            });
            for (Pawn pawn : table.pawns.values()) {
                if (pawn.trapUntil > 0 && t >= pawn.trapUntil) {
                    soak(room, table, pawn, t);
                } else if (pawn.downUntil > 0 && t >= pawn.downUntil) {
                    pawn.downUntil = 0;
                    pawn.safeUntil = t + SAFE_MS;
                    changed(room, table, pawn);
                } else if (pawn.chest >= 0 && t >= pawn.chestUntil) {
                    pawn.chest = -1;
                    pawn.safeUntil = t + SAFE_MS;
                    changed(room, table, pawn);
                }
            }
            rain(table, t);
        }
    }

    private Pawn seat(Table table, Player p) {
        Pawn pawn = new Pawn();
        pawn.id = p.userId;
        pawn.seenCorrect = p.correct;
        pawn.seenAnswered = p.answered;
        boolean[] taken = new boolean[SEATS];
        for (Pawn other : table.pawns.values()) taken[other.seat] = true;
        // A seventh player of a table shares a corner: tables are drawn with at most six.
        pawn.seat = table.pawns.size() % SEATS;
        for (int seat = 0; seat < SEATS; seat++) {
            if (!taken[seat]) {
                pawn.seat = seat;
                break;
            }
        }
        place(pawn);
        table.pawns.put(p.userId, pawn);
        return pawn;
    }

    private static void place(Pawn pawn) {
        pawn.x = PopMaze.SEAT_SPOTS[pawn.seat][0];
        pawn.y = PopMaze.SEAT_SPOTS[pawn.seat][1];
        pawn.steps = STEP_BURST;
    }

    /** A new maze for the round and everyone back at the starting powers: only the score stays. */
    private void deal(Room room, Table table, int round) {
        Pawn best = null;
        for (Pawn pawn : table.pawns.values()) if (pawn.roundScore > 0 && (best == null || pawn.roundScore > best.roundScore)) best = pawn;
        Player winner = best == null ? null : room.players.get(best.id);
        table.best = winner == null ? "" : winner.displayName;
        table.round = round;
        PopMaze.lay(table.cells, round, random);
        table.kernels.clear();
        table.items.clear();
        table.blasts.clear();
        table.shut.clear();
        table.events.clear();
        table.rainAt = 0;
        for (Pawn pawn : table.pawns.values()) {
            pawn.out = 0;
            pawn.kernels = 1;
            pawn.reach = START_REACH;
            pawn.speed = 0;
            pawn.trapUntil = 0;
            pawn.downUntil = 0;
            pawn.safeUntil = 0;
            pawn.chest = -1;
            pawn.moved = false;
            pawn.roundScore = 0;
            place(pawn);
            report(room, pawn);
        }
        table.fresh = true;
    }

    /**
     * An answer since the last look. In a bubble: right frees the player where they are, wrong soaks them. At a chest:
     * right is a level, wrong is nothing, and the player walks on either way. Anywhere else it counts for nothing.
     */
    private void settle(Room room, Table table, Pawn pawn, long t) {
        Player p = room.players.get(pawn.id);
        if (p == null || p.answered <= pawn.seenAnswered) return;
        boolean right = p.correct > pawn.seenCorrect;
        pawn.seenAnswered = p.answered;
        pawn.seenCorrect = p.correct;
        if (pawn.trapUntil > 0) {
            if (!right) {
                soak(room, table, pawn, t);
                return;
            }
            if (pawn.owed) score(room, pawn, SCORE_RIGHT);
            pawn.trapUntil = 0;
            pawn.safeUntil = t + SAFE_MS;
            note(table, "free", pawn, null, "");
        } else if (pawn.chest >= 0) {
            pawn.chest = -1;
            pawn.safeUntil = t + SAFE_MS;
            if (right) score(room, pawn, SCORE_RIGHT);
            note(table, "chest", pawn, null, right ? upgrade(room, pawn) : "");
        } else {
            return;
        }
        changed(room, table, pawn);
    }

    /** The bubble burst: back at the seat for a moment, one level down. */
    private void soak(Room room, Table table, Pawn pawn, long t) {
        pawn.trapUntil = 0;
        downgrade(pawn);
        pawn.downUntil = t + SOAK_MS;
        pawn.moved = false;
        place(pawn);
        note(table, "soak", pawn, null, "");
        changed(room, table, pawn);
    }

    /** What a broken crate left behind: one more balloon, a longer splash, quicker feet, or a star. A thing the player is already full of is worth a star. */
    private static void pick(Room room, Pawn pawn, String item) {
        switch (item) {
            case "MORE" -> { if (pawn.kernels < MAX_KERNELS) pawn.kernels++; else score(room, pawn, SCORE_STAR); }
            case "REACH" -> { if (pawn.reach < MAX_REACH) pawn.reach++; else score(room, pawn, SCORE_STAR); }
            case "FAST" -> { if (pawn.speed < STEP_MS.length - 1) pawn.speed++; else score(room, pawn, SCORE_STAR); }
            default -> score(room, pawn, SCORE_STAR);
        }
    }

    /** One level of what the player has least of, named as the thing a crate would leave. Everything full: a star. */
    private static String upgrade(Room room, Pawn pawn) {
        int kernels = pawn.kernels < MAX_KERNELS ? pawn.kernels - 1 : Integer.MAX_VALUE;
        int reach = pawn.reach < MAX_REACH ? pawn.reach - START_REACH : Integer.MAX_VALUE;
        int speed = pawn.speed < STEP_MS.length - 1 ? pawn.speed : Integer.MAX_VALUE;
        int least = Math.min(reach, Math.min(kernels, speed));
        String item = least == Integer.MAX_VALUE ? "STAR" : kernels == least ? "MORE" : reach == least ? "REACH" : "FAST";
        pick(room, pawn, item);
        return item;
    }

    /** Being soaked costs one level of what the player has most of. */
    private static void downgrade(Pawn pawn) {
        int most = Math.max(pawn.reach - START_REACH, Math.max(pawn.kernels - 1, pawn.speed));
        if (most == 0) return;
        if (pawn.reach - START_REACH == most) pawn.reach--;
        else if (pawn.kernels - 1 == most) pawn.kernels--;
        else pawn.speed--;
    }

    /** Balloons nobody dropped, one at a time on a free square, while the round runs out. */
    private void rain(Table table, long t) {
        if (t % ROUND_MS < ROUND_MS - RAIN_MS || t < table.rainAt) return;
        table.rainAt = t + RAIN_EVERY_MS;
        for (int tries = 0; tries < 8; tries++) {
            int cell = random.nextInt(W * H);
            if (table.cells[cell] != FLOOR || kernelAt(table, cell) != null) continue;
            // Never on somebody's head: the fuse is a fair warning only from beside it.
            if (table.pawns.values().stream().anyMatch(pawn -> pawn.y * W + pawn.x == cell)) continue;
            Kernel kernel = new Kernel();
            kernel.id = ++table.nextId;
            kernel.cell = cell;
            kernel.owner = "";
            kernel.reach = RAIN_REACH;
            kernel.at = t + FUSE_MS;
            table.kernels.add(kernel);
            table.events.add(PopViews.kernel(table, kernel));
            return;
        }
    }

    // ---- what a player does ---------------------------------------------------------------------------------

    /**
     * One step to a square beside the player's, or a bump into a golden chest there. False when it is not allowed:
     * the client is told where it really is.
     */
    public boolean move(Room room, Player player, int x, int y, long now) {
        Table table = room.pop.get(player.team);
        Pawn pawn = table == null ? null : table.pawns.get(player.userId);
        long t = clock(room, now);
        if (pawn == null || room.status != Status.RUNNING || !playing(t) || !pawn.up()) return false;
        if (x < 0 || y < 0 || x >= W || y >= H || Math.abs(x - pawn.x) + Math.abs(y - pawn.y) != 1) return false;
        int cell = y * W + x;
        if (table.cells[cell] == CHEST) {
            // The chest opens for whoever bumps first; they stay where they are, safe while they answer.
            table.cells[cell] = CHEST_SHUT;
            table.shut.put(cell, t + CHEST_REST_MS);
            table.events.add(Map.of("k", "c", "cell", cell, "v", String.valueOf(CHEST_SHUT)));
            pawn.chest = cell;
            pawn.chestUntil = t + CHEST_ASK_MS;
            pawn.moved = true;
            changed(room, table, pawn);
            return true;
        }
        if (table.cells[cell] != FLOOR || kernelAt(table, cell) != null) return false;
        pawn.steps = Math.min(STEP_BURST, pawn.steps + (t - pawn.stepAt) / (STEP_MS[pawn.speed] * STEP_SLACK));
        pawn.stepAt = t;
        if (pawn.steps < 1) return false;
        pawn.steps--;
        pawn.x = x;
        pawn.y = y;
        pawn.moved = true;
        table.events.add(Map.of("k", "m", "seat", pawn.seat, "x", x, "y", y));
        // Two players reaching for the same thing: the room handles one message at a time, the first step has it.
        String item = table.items.remove(cell);
        if (item != null) {
            pick(room, pawn, item);
            table.events.add(Map.of("k", "t", "cell", cell, "seat", pawn.seat));
            changed(room, table, pawn);
        }
        Blast blast = table.blasts.get(cell);
        if (blast != null && blast.until() > t) caught(room, table, pawn, blast.owner(), t);
        return true;
    }

    /** Drops a kernel under the player. False when there is none left to drop, or one lies there already. */
    public boolean drop(Room room, Player player, long now) {
        Table table = room.pop.get(player.team);
        Pawn pawn = table == null ? null : table.pawns.get(player.userId);
        long t = clock(room, now);
        if (pawn == null || room.status != Status.RUNNING || !playing(t) || !pawn.up()) return false;
        int cell = pawn.y * W + pawn.x;
        if (pawn.out >= pawn.kernels || kernelAt(table, cell) != null) return false;
        Kernel kernel = new Kernel();
        kernel.id = ++table.nextId;
        kernel.cell = cell;
        kernel.owner = pawn.id;
        kernel.reach = pawn.reach;
        kernel.at = t + FUSE_MS;
        table.kernels.add(kernel);
        pawn.out++;
        pawn.moved = true;
        table.events.add(PopViews.kernel(table, kernel));
        return true;
    }

    /** The PET the player is drawn as. Anything that does not look like one is dropped. */
    public void pet(Room room, Player player, String look) {
        Table table = room.pop.get(player.team);
        Pawn pawn = table == null ? null : table.pawns.get(player.userId);
        if (pawn == null || !look.matches("[a-z0-9_]{1,24}:[1-9]") || look.equals(pawn.look)) return;
        pawn.look = look;
        changed(room, table, pawn);
    }

    // ---- popping --------------------------------------------------------------------------------------------

    private static Kernel due(Table table, long t) {
        Kernel first = null;
        for (Kernel kernel : table.kernels) {
            if (kernel.at <= t && (first == null || kernel.at < first.at)) first = kernel;
        }
        return first;
    }

    private static Kernel kernelAt(Table table, int cell) {
        for (Kernel kernel : table.kernels) if (kernel.cell == cell) return kernel;
        return null;
    }

    /** Pops a kernel and every kernel its water reaches. A wall or a chest stops the water; a crate stops it and breaks. */
    private void burst(Room room, Table table, Kernel first, long t) {
        Deque<Kernel> queue = new ArrayDeque<>();
        Map<Integer, String> reached = new LinkedHashMap<>();
        List<Integer> ids = new ArrayList<>();
        List<Integer> crates = new ArrayList<>();
        table.kernels.remove(first);
        queue.add(first);
        while (!queue.isEmpty()) {
            Kernel kernel = queue.poll();
            ids.add(kernel.id);
            Pawn owner = table.pawns.get(kernel.owner);
            if (owner != null) owner.out = Math.max(0, owner.out - 1);
            reached.putIfAbsent(kernel.cell, kernel.owner);
            for (int[] side : SIDES) {
                for (int i = 1; i <= kernel.reach; i++) {
                    int x = kernel.cell % W + side[0] * i;
                    int y = kernel.cell / W + side[1] * i;
                    if (x < 0 || y < 0 || x >= W || y >= H) break;
                    int cell = y * W + x;
                    if (solid(table.cells[cell])) break;
                    reached.putIfAbsent(cell, kernel.owner);
                    if (table.cells[cell] == CRATE) {
                        if (!crates.contains(cell)) crates.add(cell);
                        break;
                    }
                    Kernel other = kernelAt(table, cell);
                    if (other != null) {
                        table.kernels.remove(other);
                        queue.add(other);
                    }
                }
            }
        }
        List<List<Object>> drops = new ArrayList<>();
        for (int cell : crates) {
            table.cells[cell] = FLOOR;
            double roll = random.nextDouble();
            String item = roll < 0.14 ? "MORE" : roll < 0.28 ? "REACH" : roll < 0.36 ? "FAST" : roll < 0.54 ? "STAR" : null;
            if (item != null) {
                table.items.put(cell, item);
                drops.add(List.of(cell, item));
            }
        }
        reached.forEach((cell, owner) -> table.blasts.put(cell, new Blast(t + BLAST_MS, owner)));
        table.events.add(Map.of("k", "x", "ids", ids, "cells", List.copyOf(reached.keySet()), "crates", crates, "drops", drops));
        for (Pawn pawn : table.pawns.values()) {
            String owner = reached.get(pawn.y * W + pawn.x);
            if (owner != null) caught(room, table, pawn, owner, t);
        }
    }

    /** Into a bubble. Who trapped a rival is paid now, whatever the rival answers. */
    private void caught(Room room, Table table, Pawn pawn, String ownerId, long t) {
        if (!pawn.up() || t < pawn.safeUntil) return;
        Pawn owner = table.pawns.get(ownerId);
        boolean rival = owner != null && owner != pawn;
        if (rival && pawn.moved) {
            owner.catches++;
            score(room, owner, SCORE_TRAP);
            changed(room, table, owner);
        }
        pawn.owed = rival && pawn.moved;
        pawn.trapUntil = t + TRAP_MS;
        note(table, "trap", pawn, pawn.owed ? owner : null, "");
        changed(room, table, pawn);
    }

    /** Something worth a line on the screens of the table: who, by whom (seat, -1 for nobody), and what a chest gave. */
    private static void note(Table table, String what, Pawn pawn, Pawn by, String item) {
        table.events.add(Map.of("k", "n", "what", what, "seat", pawn.seat, "by", by == null ? -1 : by.seat, "item", item));
    }

    // ---- score and views ------------------------------------------------------------------------------------

    private static void score(Room room, Pawn pawn, int points) {
        pawn.roundScore += points;
        Player p = room.players.get(pawn.id);
        if (p == null) return;
        p.score += points;
        report(room, pawn);
        room.boardDirty = true;
    }

    /** What the host's list shows of a player: points of this round and players trapped. */
    private static void report(Room room, Pawn pawn) {
        Player p = room.players.get(pawn.id);
        if (p == null) return;
        p.value = pawn.roundScore;
        p.lives = Math.min(99, pawn.catches);
        room.playersDirty = true;
        room.stateDirty = true;
    }

    private static void changed(Room room, Table table, Pawn pawn) {
        Map<String, Object> event = PopViews.pawn(room, pawn);
        event.put("k", "p");
        table.events.add(event);
    }

    /** Where the player really is, for a client whose step was refused; null without a table. */
    public Map<String, Object> spot(Room room, Player player) {
        Table table = room.pop.get(player.team);
        Pawn pawn = table == null ? null : table.pawns.get(player.userId);
        return pawn == null ? null : Map.of("x", pawn.x, "y", pawn.y);
    }

    /** The whole table: nothing on it is hidden from its players. Null while the player has none. */
    public Map<String, Object> view(Room room, Player player) {
        Table table = player == null ? null : room.pop.get(player.team);
        return table == null || table.round < 0 ? null : view(room, table);
    }

    public Map<String, Object> view(Room room, Table table) {
        return PopViews.table(room, table);
    }

    /** Removes what the players of a table have been told. */
    public static List<Map<String, Object>> drain(Table table) {
        List<Map<String, Object>> events = table.events;
        table.events = new ArrayList<>();
        return events;
    }
}
