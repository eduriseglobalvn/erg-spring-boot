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
 * balloons (a "kernel" in this code and on the wire) that burst in a cross of water, crates break and may leave
 * something behind, a player caught in the splash sits in a bubble for a few seconds.
 *
 * <p>The server keeps everything that decides a result: the maze, the kernels (when they are dropped, when they pop,
 * which squares they reach), the things lying on the floor, who is caught and the score. A client only says "one
 * step to this square" and "drop here"; a step is checked (next square, free, not faster than the player's speed).
 *
 * <p>Power comes from what broken crates leave behind and, more reliably, from right answers, which are never asked
 * while a player is running: a match is a chain of rounds, each a
 * station ({@link #STATION_MS}, questions for everybody) followed by play ({@link #PLAY_MS}); a player who is out
 * gets a question too, and a right answer brings them back early. The answers themselves go through
 * {@link GameEngine}; this class only watches {@code Player.correct} grow.
 *
 * <p>All times are on the room's game clock ({@code now - room.clockZero}), which stands still while the host pauses.
 * No I/O; the caller holds the room lock.
 */
public final class PopEngine {

    public static final String TYPE = "POP";

    static final int W = 13;
    static final int H = 11;
    static final int STATION_MS = 30_000;
    static final int PLAY_MS = 70_000;
    static final int ROUND_MS = STATION_MS + PLAY_MS;
    /** An answer sent in the last moment of the station still counts for it. */
    static final int STATION_GRACE_MS = 1_500;
    static final int FUSE_MS = 2_500;
    /** How long the popcorn stays on a square; walking into it is being caught. */
    static final int BLAST_MS = 450;
    static final int DOWN_MS = 8_000;
    /** A right answer while out brings the player back after this long. */
    static final int QUICK_BACK_MS = 1_000;
    static final int SAFE_MS = 2_000;
    /** Milliseconds a step takes, by speed level. */
    static final int[] STEP_MS = {250, 215, 185, 160};
    /** Steps a player may be ahead of the clock: covers the jitter of a network, gives a cheat nothing more. */
    static final double STEP_BURST = 2;
    /** The server's clock allows steps a tenth faster than the client takes them. */
    static final double STEP_SLACK = 0.9;
    static final int MAX_KERNELS = 4;
    static final int MAX_REACH = 5;
    static final int STATION_GIFTS = 3;
    static final int SEATS = 6;
    static final int LAYOUTS = 4;

    static final int SCORE_CRATE = 2;
    static final int SCORE_STAR = 10;
    static final int SCORE_GEM = 30;
    static final int SCORE_CATCH = 50;
    static final int SCORE_RIGHT = 30;
    /** For a round of play without being caught. */
    static final int SCORE_UNCAUGHT = 20;

    static final char FLOOR = '.';
    static final char WALL = '#';
    static final char CRATE = 'x';

    private static final int[][] SEAT_SPOTS = {{0, 0}, {W - 1, H - 1}, {W - 1, 0}, {0, H - 1}, {W / 2, 0}, {W / 2, H - 1}};
    /** Share of the free squares that start with a crate, by layout: room to run, as the boards are seen from near. */
    private static final double[] CRATE_SHARE = {0.45, 0.38, 0.42, 0.35};
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static final class Pawn {
        String id;
        int seat;
        int x;
        int y;
        int kernels = 1;
        int reach = 1;
        int speed;
        boolean shield;
        /** Kernels of this player lying on the board. */
        int out;
        /** Game time at which the player is back; 0 while on the board. */
        long downUntil;
        long safeUntil;
        double steps = STEP_BURST;
        long stepAt;
        int seenCorrect;
        int gifts;
        int giftRound = -1;
        boolean giftedDown;
        /** Since coming on the board: catching a player who never moved pays nothing. */
        boolean moved;
        boolean played;
        boolean caught;
        boolean away;
        int catches;
        int roundScore;
        /** "species:level" of the PET the player is drawn as; looks only. */
        String look = "";

        boolean up() {
            return downUntil == 0 && !away;
        }
    }

    static final class Kernel {
        int id;
        int cell;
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
        return t % ROUND_MS >= STATION_MS;
    }

    // ---- time-driven ----------------------------------------------------------------------------------------

    /** Seats newcomers, deals a maze per round, pays answers, pops kernels and brings caught players back. */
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
            for (Pawn pawn : table.pawns.values()) reward(room, table, pawn, t, round);
            if (!play) continue;
            for (Kernel due = due(table, t); due != null; due = due(table, t)) burst(room, table, due, t);
            table.blasts.values().removeIf(blast -> blast.until() <= t);
            for (Pawn pawn : table.pawns.values()) {
                if (pawn.downUntil == 0 || t < pawn.downUntil) continue;
                pawn.downUntil = 0;
                pawn.safeUntil = t + SAFE_MS;
                // Out of the bubble on the square where it closed: the two safe seconds are for walking away.
                pawn.moved = false;
                changed(room, table, pawn);
            }
        }
    }

    private Pawn seat(Table table, Player p) {
        Pawn pawn = new Pawn();
        pawn.id = p.userId;
        pawn.seenCorrect = p.correct;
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
        pawn.x = SEAT_SPOTS[pawn.seat][0];
        pawn.y = SEAT_SPOTS[pawn.seat][1];
        pawn.steps = STEP_BURST;
    }

    /** A new maze for the round; what a player has earned stays. */
    private void deal(Room room, Table table, int round) {
        payUncaught(room, table);
        table.round = round;
        int layout = round % LAYOUTS;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                char cell = wall(layout, x, y) ? WALL : FLOOR;
                if (cell == FLOOR && !nearSeat(x, y) && random.nextDouble() < CRATE_SHARE[layout]) cell = CRATE;
                table.cells[y * W + x] = cell;
            }
        }
        table.kernels.clear();
        table.items.clear();
        table.blasts.clear();
        table.events.clear();
        for (Pawn pawn : table.pawns.values()) {
            pawn.out = 0;
            pawn.downUntil = 0;
            pawn.safeUntil = 0;
            pawn.moved = false;
            pawn.played = false;
            pawn.caught = false;
            pawn.roundScore = 0;
            place(pawn);
            report(room, pawn);
        }
        table.fresh = true;
    }

    /** Pays the round that is over, once: {@code played} starts again with the next one. */
    private static void payUncaught(Room room, Table table) {
        for (Pawn pawn : table.pawns.values()) {
            if (pawn.played && !pawn.caught) score(room, pawn, SCORE_UNCAUGHT);
            pawn.played = false;
        }
    }

    /**
     * The match is over: no next round will pay the last one, so it is paid here if it was played to its end. A round
     * cut short, by the length of the match or by the host, pays nothing.
     */
    public void close(Room room, long now) {
        if (!TYPE.equals(room.gameType)) return;
        // A match ended while paused stopped at the pause; otherwise it never runs past its end.
        long t = clock(room, room.pausedRemainingMs > 0 ? room.pausedAt : Math.min(now, room.endsAt));
        for (Table table : room.pop.values()) {
            if (table.round >= 0 && t >= (table.round + 1L) * ROUND_MS) payUncaught(room, table);
        }
    }

    /** Four mazes that take turns, so two rounds in a row never play alike. */
    static boolean wall(int layout, int x, int y) {
        return switch (layout) {
            case 0 -> x % 2 == 1 && y % 2 == 1;
            case 1 -> x % 2 == 1 && y % 2 == 1 && (x + y) % 4 == 0;
            case 2 -> ((y == 3 || y == 7) && x % 5 != 1) || (y == 5 && (x == 3 || x == 9));
            default -> (x == 6 && y >= 2 && y <= 8 && y != 5) || (y == 5 && ((x >= 2 && x <= 4) || (x >= 8 && x <= 10)))
                    || (x % 4 == 1 && y % 4 == 1);
        };
    }

    /** A seat and the squares beside it stay empty: room to drop the first kernel and step out of its way. */
    private static boolean nearSeat(int x, int y) {
        for (int[] spot : SEAT_SPOTS) {
            if (Math.abs(spot[0] - x) + Math.abs(spot[1] - y) <= 1) return true;
        }
        return false;
    }

    /** Right answers since the last look: at the station each of the first three is an upgrade, while out the first one is, and brings the player back. */
    private void reward(Room room, Table table, Pawn pawn, long t, int round) {
        Player p = room.players.get(pawn.id);
        if (p == null || p.correct <= pawn.seenCorrect) return;
        int right = p.correct - pawn.seenCorrect;
        pawn.seenCorrect = p.correct;
        boolean station = t % ROUND_MS < STATION_MS + STATION_GRACE_MS;
        if (pawn.downUntil > 0) {
            score(room, pawn, SCORE_RIGHT * right);
            if (!pawn.giftedDown) {
                pawn.giftedDown = true;
                upgrade(pawn);
                pawn.downUntil = Math.min(pawn.downUntil, t + QUICK_BACK_MS);
            }
        } else if (station) {
            if (pawn.giftRound != round) {
                pawn.giftRound = round;
                pawn.gifts = 0;
            }
            score(room, pawn, SCORE_RIGHT * right);
            for (int i = 0; i < right && pawn.gifts < STATION_GIFTS; i++) {
                pawn.gifts++;
                // A full station: a shield on top.
                if (pawn.gifts == STATION_GIFTS) pawn.shield = true;
                upgrade(pawn);
            }
        } else {
            // Answered while running about: clients show no question then, so this pays nothing.
            return;
        }
        changed(room, table, pawn);
    }

    /** What a broken crate left behind: one more balloon, a longer splash, quicker feet, or points. A thing the player is already full of is worth a star. */
    private static void pick(Room room, Pawn pawn, String item) {
        switch (item) {
            case "MORE" -> { if (pawn.kernels < MAX_KERNELS) pawn.kernels++; else score(room, pawn, SCORE_STAR); }
            case "REACH" -> { if (pawn.reach < MAX_REACH) pawn.reach++; else score(room, pawn, SCORE_STAR); }
            case "FAST" -> { if (pawn.speed < STEP_MS.length - 1) pawn.speed++; else score(room, pawn, SCORE_STAR); }
            case "GEM" -> score(room, pawn, SCORE_GEM);
            default -> score(room, pawn, SCORE_STAR);
        }
    }

    /** One level of what the player has least of: reach, kernels, speed. Everything full: a shield. */
    private static void upgrade(Pawn pawn) {
        int reach = pawn.reach < MAX_REACH ? pawn.reach - 1 : Integer.MAX_VALUE;
        int kernels = pawn.kernels < MAX_KERNELS ? pawn.kernels - 1 : Integer.MAX_VALUE;
        int speed = pawn.speed < STEP_MS.length - 1 ? pawn.speed : Integer.MAX_VALUE;
        int least = Math.min(reach, Math.min(kernels, speed));
        if (least == Integer.MAX_VALUE) pawn.shield = true;
        else if (reach == least) pawn.reach++;
        else if (kernels == least) pawn.kernels++;
        else pawn.speed++;
    }

    /** Being caught costs one level of what the player has most of. */
    private static void downgrade(Pawn pawn) {
        int most = Math.max(pawn.reach - 1, Math.max(pawn.kernels - 1, pawn.speed));
        if (most == 0) return;
        if (pawn.reach - 1 == most) pawn.reach--;
        else if (pawn.kernels - 1 == most) pawn.kernels--;
        else pawn.speed--;
    }

    // ---- what a player does ---------------------------------------------------------------------------------

    /** One step to a square beside the player's. False when the step is not allowed: the client is told where it really is. */
    public boolean move(Room room, Player player, int x, int y, long now) {
        Table table = room.pop.get(player.team);
        Pawn pawn = table == null ? null : table.pawns.get(player.userId);
        long t = clock(room, now);
        if (pawn == null || room.status != Status.RUNNING || !playing(t) || !pawn.up()) return false;
        if (x < 0 || y < 0 || x >= W || y >= H || Math.abs(x - pawn.x) + Math.abs(y - pawn.y) != 1) return false;
        int cell = y * W + x;
        if (table.cells[cell] != FLOOR || kernelAt(table, cell) != null) return false;
        pawn.steps = Math.min(STEP_BURST, pawn.steps + (t - pawn.stepAt) / (STEP_MS[pawn.speed] * STEP_SLACK));
        pawn.stepAt = t;
        if (pawn.steps < 1) return false;
        pawn.steps--;
        pawn.x = x;
        pawn.y = y;
        pawn.moved = true;
        pawn.played = true;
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
        pawn.played = true;
        table.events.add(kernelView(table, kernel));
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

    /** Pops a kernel and every kernel its popcorn reaches. A wall stops the popcorn; a crate stops it and breaks. */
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
                    if (table.cells[cell] == WALL) break;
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
            Pawn breaker = table.pawns.get(reached.get(cell));
            if (breaker != null) score(room, breaker, SCORE_CRATE);
            double roll = random.nextDouble();
            String item = roll < 0.10 ? "MORE" : roll < 0.20 ? "REACH" : roll < 0.27 ? "FAST" : roll < 0.42 ? "STAR" : roll < 0.47 ? "GEM" : null;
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
        for (String id : new java.util.HashSet<>(reached.values())) {
            Pawn breaker = table.pawns.get(id);
            if (breaker != null) changed(room, table, breaker);
        }
    }

    private void caught(Room room, Table table, Pawn pawn, String ownerId, long t) {
        if (!pawn.up() || t < pawn.safeUntil) return;
        if (pawn.shield) {
            pawn.shield = false;
            pawn.safeUntil = t + SAFE_MS;
            changed(room, table, pawn);
            return;
        }
        Pawn owner = table.pawns.get(ownerId);
        if (owner != null && owner != pawn && pawn.moved) {
            owner.catches++;
            score(room, owner, SCORE_CATCH);
            changed(room, table, owner);
        }
        pawn.downUntil = t + DOWN_MS;
        pawn.giftedDown = false;
        pawn.caught = true;
        downgrade(pawn);
        changed(room, table, pawn);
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

    /** What the host's list shows of a player: points of this round, round number, players caught. */
    private static void report(Room room, Pawn pawn) {
        Player p = room.players.get(pawn.id);
        if (p == null) return;
        p.value = pawn.roundScore;
        p.lives = Math.min(99, pawn.catches);
        room.playersDirty = true;
        room.stateDirty = true;
    }

    private static void changed(Room room, Table table, Pawn pawn) {
        Map<String, Object> event = pawnView(room, pawn);
        event.put("k", "p");
        table.events.add(event);
    }

    private static Map<String, Object> pawnView(Room room, Pawn pawn) {
        Player p = room.players.get(pawn.id);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", pawn.id);
        view.put("name", p == null ? "" : p.displayName);
        view.put("seat", pawn.seat);
        view.put("x", pawn.x);
        view.put("y", pawn.y);
        view.put("kernels", pawn.kernels);
        view.put("reach", pawn.reach);
        view.put("speed", pawn.speed);
        view.put("shield", pawn.shield);
        view.put("down", pawn.downUntil);
        view.put("safe", pawn.safeUntil);
        view.put("away", pawn.away);
        view.put("gifts", pawn.gifts);
        view.put("score", p == null ? 0 : p.score);
        view.put("look", pawn.look);
        return view;
    }

    private static Map<String, Object> kernelView(Table table, Kernel kernel) {
        Pawn owner = table.pawns.get(kernel.owner);
        return Map.of("k", "b", "id", kernel.id, "cell", kernel.cell, "seat", owner == null ? 0 : owner.seat,
                "reach", kernel.reach, "at", kernel.at);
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
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("table", table.no);
        view.put("round", table.round);
        view.put("w", W);
        view.put("h", H);
        view.put("cells", new String(table.cells));
        view.put("pawns", table.pawns.values().stream().map(pawn -> pawnView(room, pawn)).toList());
        view.put("kernels", table.kernels.stream().map(kernel -> kernelView(table, kernel)).toList());
        List<List<Object>> items = new ArrayList<>();
        table.items.forEach((cell, item) -> items.add(List.of(cell, item)));
        view.put("items", items);
        view.put("rules", Map.of("stationMs", STATION_MS, "playMs", PLAY_MS, "fuseMs", FUSE_MS, "blastMs", BLAST_MS,
                "downMs", DOWN_MS, "stepMs", STEP_MS, "seats", SEAT_SPOTS));
        return view;
    }

    /** Removes what the players of a table have been told. */
    public static List<Map<String, Object>> drain(Table table) {
        List<Map<String, Object>> events = table.events;
        table.events = new ArrayList<>();
        return events;
    }
}
