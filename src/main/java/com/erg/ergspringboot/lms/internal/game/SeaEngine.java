package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.FeedItem;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the SEA game (Hải Chiến Tri Thức): every player hides a fleet on a grid and shoots at the fleet of the
 * next player of their group, with shells earned by answering. The server keeps every fleet; a player is only ever
 * sent their own ships, the squares shot on their target and the target's sunk ships.
 *
 * <p>A turn is played by the whole group at once: ASK (everybody answers one question of an ordinary round,
 * {@code round.request}), FIRE (whoever was right shoots), SHOW (a short look). A group is a ring: with two players
 * they shoot at each other, with three A shoots B, B shoots C, C shoots A. A player alone shoots the server's fleet.
 * Nobody is ever out: a fleet that is all sunk is replaced at the next turn.
 *
 * <p>Deadlines are on the game clock ({@code now - room.clockZero}), which stands still while the room is paused.
 * {@code games/SEA.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing, and {@link #advance} overwrites it.
 */
final class SeaEngine {

    static final String TYPE = "SEA";
    static final int SIDE = 8;
    static final int CELLS = SIDE * SIDE;
    static final int[] SHIPS = {4, 3, 2, 2};
    static final long ASK_MS = 30_000;
    static final long FIRE_MS = 12_000;
    static final long SHOW_MS = 2_500;
    static final int SHELLS = 2;
    /** Right answers in a row from which a right answer brings one more shell. */
    static final int STREAK = 3;
    static final int RIGHT_POINTS = 20;
    static final int HIT_POINTS = 30;
    static final int SINK_POINTS = 50;
    static final int FLEET_POINTS = 200;
    static final int MISS = 1;
    static final int HIT = 2;

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Ship {
        public int[] cells;
        public int hits;

        boolean sunk() {
            return hits >= cells.length;
        }
    }

    public static class Fleet {
        /** Counts the fleets of this seat, so a client can tell a new sea from the old one. */
        public int no = 1;
        public List<Ship> ships = new ArrayList<>();
        /** Per square: 0 not shot, {@link #MISS} or {@link #HIT}. */
        public int[] shot = new int[CELLS];

        boolean down() {
            return ships.stream().allMatch(Ship::sunk);
        }
    }

    public static class Seat {
        public String id;
        public Fleet fleet;
        /** Answers the player had given when this turn's question was asked. */
        public int base;
        /** This turn's answer; null until it came. */
        public Boolean right;
        public int shells;
    }

    public static class Table {
        public int no;
        public List<String> order = new ArrayList<>();
        public Map<String, Seat> seats = new LinkedHashMap<>();
        /** The server's fleet, shot at by a player who is alone. */
        public Seat ghost;
        public int turn;
        /** Empty before the first turn, then ASK, FIRE or SHOW. */
        public String phase = "";
        public long deadline;
        public transient boolean dirty;
    }

    private final RandomGenerator random;

    SeaEngine(RandomGenerator random) {
        this.random = random;
    }

    /** Seats newcomers and moves every group on: answers that came in, phases that are over. */
    void advance(Room room, long now) {
        if (room.status != Status.RUNNING) return;
        long clock = now - room.clockZero;
        for (Player p : room.players.values()) {
            if (p.team == 0) continue;
            Table t = room.sea.computeIfAbsent(p.team, no -> {
                Table created = new Table();
                created.no = no;
                return created;
            });
            if (t.seats.containsKey(p.userId)) continue;
            Seat seat = seat(p.userId);
            seat.base = p.answered;
            t.seats.put(p.userId, seat);
            t.order.add(p.userId);
            t.dirty = true;
        }
        for (Table t : room.sea.values()) {
            step(room, t, clock);
            // What the host is shown of a player comes from here, whatever a client reported.
            for (Seat s : t.seats.values()) {
                Player p = room.players.get(s.id);
                p.value = p.score;
                p.lives = afloat(s.fleet);
                p.activity = "";
            }
        }
    }

    private void step(Room room, Table t, long clock) {
        switch (t.phase) {
            case "ASK" -> {
                boolean waiting = false;
                for (Seat s : t.seats.values()) {
                    Player p = room.players.get(s.id);
                    if (s.right == null && p.answered > s.base) {
                        s.right = p.log.getLast().correct();
                        if (s.right) {
                            s.shells = p.streak >= STREAK ? SHELLS + 1 : SHELLS;
                            score(room, p, RIGHT_POINTS);
                        }
                        t.dirty = true;
                    }
                    waiting |= s.right == null && room.connections.containsKey(s.id);
                }
                if (waiting && clock < t.deadline) return;
                boolean armed = false;
                for (Seat s : t.seats.values()) {
                    if (s.right == null) s.right = false;
                    armed |= s.shells > 0;
                }
                phase(t, armed ? "FIRE" : "SHOW", clock + (armed ? FIRE_MS : SHOW_MS));
            }
            case "FIRE" -> {
                boolean aiming = t.seats.values().stream().anyMatch(s -> s.shells > 0 && room.connections.containsKey(s.id));
                if (aiming && clock < t.deadline) return;
                // Shells left when the time is up are fired for the player, at random.
                for (Seat s : t.seats.values()) {
                    while (s.shells > 0) shoot(room, t, s, freeCell(target(t, s).fleet));
                }
                phase(t, "SHOW", clock + SHOW_MS);
            }
            case "SHOW" -> {
                if (clock >= t.deadline) ask(room, t, clock);
            }
            default -> ask(room, t, clock);
        }
    }

    private void ask(Room room, Table t, long clock) {
        t.turn++;
        if (t.ghost != null && t.ghost.fleet.down()) t.ghost.fleet = deploy(t.ghost.fleet.no + 1);
        for (Seat s : t.seats.values()) {
            if (s.fleet.down()) s.fleet = deploy(s.fleet.no + 1);
            s.right = null;
            s.shells = 0;
            s.base = room.players.get(s.id).answered;
        }
        phase(t, "ASK", clock + ASK_MS);
    }

    private static void phase(Table t, String phase, long deadline) {
        t.phase = phase;
        t.deadline = deadline;
        t.dirty = true;
    }

    /** One shell on one square of the target's sea. */
    void fire(Room room, Player player, int cell) {
        if (room.status == Status.PAUSED) throw new GameException("ROOM_PAUSED", "The game is paused");
        if (room.status != Status.RUNNING) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        Table t = room.sea.get(player.team);
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || !"FIRE".equals(t.phase) || s.shells <= 0) throw new GameException("NO_SHELL", "No shell to fire now");
        if (cell < 0 || cell >= CELLS || target(t, s).fleet.shot[cell] != 0) throw new GameException("BAD_CELL", "This square cannot be shot");
        shoot(room, t, s, cell);
    }

    private void shoot(Room room, Table t, Seat s, int cell) {
        Player p = room.players.get(s.id);
        Seat rival = target(t, s);
        Fleet fleet = rival.fleet;
        s.shells--;
        t.dirty = true;
        Ship ship = fleet.ships.stream().filter(candidate -> contains(candidate.cells, cell)).findFirst().orElse(null);
        fleet.shot[cell] = ship == null ? MISS : HIT;
        if (ship == null) return;
        ship.hits++;
        int points = HIT_POINTS;
        if (ship.sunk()) points += SINK_POINTS;
        if (fleet.down()) {
            // The sea is empty: the shells left have nothing to hit, and a new fleet comes with the next turn.
            points += FLEET_POINTS;
            s.shells = 0;
            Player loser = room.players.get(rival.id);
            String whose = loser == null ? "máy" : loser.displayName;
            room.feed.add(new FeedItem(room.clockZero + t.deadline, p.displayName + " hạ cả đội tàu của " + whose, "loot"));
        }
        score(room, p, points);
    }

    private static void score(Room room, Player p, int points) {
        p.score += points;
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** Whom this seat shoots at: the next one of the ring, or the server's fleet for a player alone. */
    private Seat target(Table t, Seat s) {
        if (t.order.size() > 1) return t.seats.get(t.order.get((t.order.indexOf(s.id) + 1) % t.order.size()));
        if (t.ghost == null) t.ghost = seat("");
        return t.ghost;
    }

    private Seat seat(String id) {
        Seat seat = new Seat();
        seat.id = id;
        seat.fleet = deploy(1);
        return seat;
    }

    /** Ships at random, along rows or columns, never on the same square. */
    Fleet deploy(int no) {
        Fleet fleet = new Fleet();
        fleet.no = no;
        boolean[] taken = new boolean[CELLS];
        for (int size : SHIPS) {
            while (true) {
                boolean across = random.nextBoolean();
                int row = random.nextInt(across ? SIDE : SIDE - size + 1);
                int col = random.nextInt(across ? SIDE - size + 1 : SIDE);
                int[] cells = new int[size];
                boolean free = true;
                for (int i = 0; i < size; i++) {
                    cells[i] = (across ? row : row + i) * SIDE + (across ? col + i : col);
                    free &= !taken[cells[i]];
                }
                if (!free) continue;
                for (int cell : cells) taken[cell] = true;
                Ship ship = new Ship();
                ship.cells = cells;
                fleet.ships.add(ship);
                break;
            }
        }
        return fleet;
    }

    private int freeCell(Fleet fleet) {
        List<Integer> free = new ArrayList<>();
        for (int cell = 0; cell < CELLS; cell++) if (fleet.shot[cell] == 0) free.add(cell);
        return free.get(random.nextInt(free.size()));
    }

    private static boolean contains(int[] cells, int cell) {
        for (int one : cells) if (one == cell) return true;
        return false;
    }

    private static int afloat(Fleet fleet) {
        return (int) fleet.ships.stream().filter(ship -> !ship.sunk()).count();
    }

    // ---- what a player is sent ------------------------------------------------------------------------------

    /** The group as one of its players sees it; null for somebody who has no seat. */
    Map<String, Object> view(Room room, Player p) {
        Table t = p == null ? null : room.sea.get(p.team);
        Seat s = t == null ? null : t.seats.get(p.userId);
        if (s == null) return null;
        Seat rival = target(t, s);
        Player rivalPlayer = room.players.get(rival.id);
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("name", rivalPlayer == null ? "" : rivalPlayer.displayName);
        target.put("online", rivalPlayer == null || room.connections.containsKey(rival.id));
        target.put("answered", rival.right != null);
        target.put("no", rival.fleet.no);
        target.put("shot", rival.fleet.shot);
        // Only what is sunk: a ship still afloat never leaves the server.
        target.put("sunk", rival.fleet.ships.stream().filter(Ship::sunk).map(ship -> ship.cells).toList());
        String hunter = t.order.size() > 1 ? t.order.get((t.order.indexOf(s.id) + t.order.size() - 1) % t.order.size()) : "";
        Player hunterPlayer = room.players.get(hunter);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("table", t.no);
        view.put("turn", t.turn);
        view.put("phase", t.phase);
        view.put("deadline", t.deadline);
        view.put("score", p.score);
        view.put("streak", p.streak);
        view.put("right", s.right);
        view.put("shells", s.shells);
        view.put("mine", Map.of("no", s.fleet.no, "ships", s.fleet.ships.stream().map(ship -> ship.cells).toList(), "shot", s.fleet.shot));
        view.put("target", target);
        view.put("hunter", hunterPlayer == null ? "" : hunterPlayer.displayName);
        return view;
    }
}
