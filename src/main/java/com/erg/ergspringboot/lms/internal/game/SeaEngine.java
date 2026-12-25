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
 * Rules of the SEA game (Hải Chiến Tri Thức): every player hides a fleet on a grid of their own and shoots at the
 * others of their group, with shells earned by answering. The server keeps every fleet; a player is only ever sent
 * their own ships, the squares shot on the other seas and the ships already sunk there.
 *
 * <p>A group first places its ships (PLACE), then plays turns, all at once: ASK (everybody answers one question of an
 * ordinary round, {@code round.request}), FIRE (whoever was right shoots at any rival), SHOW (a short look). Everybody
 * plays for themselves in a group of two to six. A player alone shoots the server's fleet. Nobody is ever out: a fleet
 * that is all sunk is replaced at the next turn, placed by the server so that the others do not wait.
 *
 * <p>Deadlines are on the game clock ({@code now - room.clockZero}), which stands still while the room is paused.
 * {@code games/SEA.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing, and {@link #advance} overwrites it.
 */
final class SeaEngine {

    static final String TYPE = "SEA";
    /** Squares along a sea shared by two; every further player of the group makes all its seas one wider. */
    static final int SIDE = 8;
    static final int[] SHIPS = {5, 4, 3, 2};
    static final long PLACE_MS = 60_000;
    static final long ASK_MS = 30_000;
    static final long FIRE_MS = 12_000;
    /** With more than one rival there is one more thing to choose. */
    static final long FIRE_CHOICE_MS = 16_000;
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
        /** Per square, row by row: 0 not shot, {@link #MISS} or {@link #HIT}. */
        public int[] shot;

        boolean down() {
            return ships.stream().allMatch(Ship::sunk);
        }
    }

    public static class Seat {
        public String id;
        /** How the player's PET looks, as their client said ("species:level"); only shown, never part of a rule. */
        public String pet = "";
        public Fleet fleet;
        /** The player is done placing the ships. */
        public boolean ready;
        /** Answers the player had given when this turn's question was asked. */
        public int base;
        /** This turn's answer; null until it came. */
        public Boolean right;
        public int shells;
    }

    /** A shell of this turn, for everybody of the group to see. */
    public record Shot(String by, String to, int cell, boolean hit, boolean sunk) { }

    public static class Table {
        public int no;
        public int side;
        public List<String> order = new ArrayList<>();
        public Map<String, Seat> seats = new LinkedHashMap<>();
        /** The server's fleet, shot at by a player who is alone. */
        public Seat ghost;
        public int turn;
        /** Empty before the start, then PLACE once, then ASK, FIRE and SHOW in turns. */
        public String phase = "";
        /** What was fired since this turn's question was asked. */
        public List<Shot> shots = new ArrayList<>();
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
                int members = (int) room.players.values().stream().filter(one -> one.team == no).count();
                created.side = SIDE + Math.clamp(members - 2, 0, 4);
                return created;
            });
            if (t.seats.containsKey(p.userId)) continue;
            Seat seat = seat(t, p.userId);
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
            case "" -> phase(t, "PLACE", clock + PLACE_MS);
            case "PLACE" -> {
                boolean placing = t.seats.values().stream().anyMatch(s -> !s.ready && room.connections.containsKey(s.id));
                if (!placing || clock >= t.deadline) ask(room, t, clock);
            }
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
                long aimFor = t.order.size() > 2 ? FIRE_CHOICE_MS : FIRE_MS;
                phase(t, armed ? "FIRE" : "SHOW", clock + (armed ? aimFor : SHOW_MS));
            }
            case "FIRE" -> {
                boolean aiming = t.seats.values().stream().anyMatch(s -> s.shells > 0 && room.connections.containsKey(s.id));
                if (aiming && clock < t.deadline) return;
                // Shells left when the time is up are fired for the player, at random.
                for (Seat s : t.seats.values()) {
                    while (s.shells > 0) {
                        List<Seat> afloat = rivals(t, s).stream().filter(rival -> !rival.fleet.down()).toList();
                        if (afloat.isEmpty()) s.shells = 0;
                        else shootAtRandom(room, t, s, afloat.get(random.nextInt(afloat.size())));
                    }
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
        t.shots.clear();
        if (t.ghost != null && t.ghost.fleet.down()) t.ghost.fleet = deploy(t.ghost.fleet.no + 1, t.side);
        for (Seat s : t.seats.values()) {
            if (s.fleet.down()) s.fleet = deploy(s.fleet.no + 1, t.side);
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

    /** Where a player wants a ship: its first square, and whether it lies along the row (else down the column). */
    record Berth(int cell, boolean across) { }

    /** The ships of a player, in the order of {@link #SHIPS}. May be sent again until the player is ready. */
    void place(Room room, Player player, List<Berth> berths, boolean ready) {
        Table t = running(room, player);
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || !"PLACE".equals(t.phase) || s.ready) throw new GameException("NOT_PLACING", "The ships are placed already");
        if (berths.size() != SHIPS.length) throw new GameException("BAD_FLEET", "Every ship needs a place");
        Fleet fleet = new Fleet();
        fleet.no = s.fleet.no;
        fleet.shot = new int[t.side * t.side];
        boolean[] taken = new boolean[t.side * t.side];
        for (int i = 0; i < SHIPS.length; i++) {
            Ship ship = berth(berths.get(i), SHIPS[i], t.side, taken);
            if (ship == null) throw new GameException("BAD_FLEET", "A ship does not fit there");
            fleet.ships.add(ship);
        }
        s.fleet = fleet;
        s.ready = ready;
        if (ready) t.dirty = true;
        room.stateDirty = true;
    }

    /** The ship on its squares, which are taken from now on; null when it leaves the sea or lies on another ship. */
    private static Ship berth(Berth at, int size, int side, boolean[] taken) {
        if (at.cell() < 0 || at.cell() >= side * side) return null;
        if ((at.across() ? at.cell() % side : at.cell() / side) + size > side) return null;
        int[] cells = new int[size];
        for (int i = 0; i < size; i++) {
            cells[i] = at.cell() + i * (at.across() ? 1 : side);
            if (taken[cells[i]]) return null;
        }
        for (int cell : cells) taken[cell] = true;
        Ship ship = new Ship();
        ship.cells = cells;
        return ship;
    }

    /** One shell on one square of a rival's sea. */
    void fire(Room room, Player player, String target, int cell) {
        Table t = running(room, player);
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || !"FIRE".equals(t.phase) || s.shells <= 0) throw new GameException("NO_SHELL", "No shell to fire now");
        Seat rival = rivals(t, s).stream().filter(one -> one.id.equals(target)).findFirst().orElse(null);
        if (rival == null || rival.fleet.down()) throw new GameException("BAD_TARGET", "This sea cannot be shot at now");
        if (cell < 0 || cell >= rival.fleet.shot.length || rival.fleet.shot[cell] != 0) {
            throw new GameException("BAD_CELL", "This square cannot be shot");
        }
        shoot(room, t, s, rival, cell);
    }

    /** The look of the player's PET, for the others of the group to see. */
    void pet(Room room, Player player, String look) {
        Table t = room.sea.get(player.team);
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || s.pet.equals(look) || !look.matches("[a-z]{1,16}:[1-9]")) return;
        s.pet = look;
        t.dirty = true;
    }

    private static Table running(Room room, Player player) {
        if (room.status == Status.PAUSED) throw new GameException("ROOM_PAUSED", "The game is paused");
        if (room.status != Status.RUNNING) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
        return room.sea.get(player.team);
    }

    private void shootAtRandom(Room room, Table t, Seat s, Seat rival) {
        List<Integer> free = new ArrayList<>();
        for (int cell = 0; cell < rival.fleet.shot.length; cell++) if (rival.fleet.shot[cell] == 0) free.add(cell);
        shoot(room, t, s, rival, free.get(random.nextInt(free.size())));
    }

    private void shoot(Room room, Table t, Seat s, Seat rival, int cell) {
        Player p = room.players.get(s.id);
        Fleet fleet = rival.fleet;
        s.shells--;
        t.dirty = true;
        Ship ship = fleet.ships.stream().filter(candidate -> contains(candidate.cells, cell)).findFirst().orElse(null);
        fleet.shot[cell] = ship == null ? MISS : HIT;
        if (ship != null) ship.hits++;
        t.shots.add(new Shot(s.id, rival.id, cell, ship != null, ship != null && ship.sunk()));
        if (ship == null) return;
        int points = HIT_POINTS;
        if (ship.sunk()) points += SINK_POINTS;
        if (fleet.down()) {
            points += FLEET_POINTS;
            // A new fleet comes with the next turn; until then shells are only good for somebody else's sea.
            for (Seat other : t.seats.values()) if (rivals(t, other).stream().allMatch(one -> one.fleet.down())) other.shells = 0;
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

    /** Whom this seat may shoot at: everybody else of the group, or the server's fleet for a player alone. */
    private List<Seat> rivals(Table t, Seat s) {
        if (t.order.size() > 1) return t.order.stream().filter(id -> !id.equals(s.id)).map(t.seats::get).toList();
        if (t.ghost == null) t.ghost = seat(t, "");
        return List.of(t.ghost);
    }

    private Seat seat(Table t, String id) {
        Seat seat = new Seat();
        seat.id = id;
        seat.fleet = deploy(1, t.side);
        return seat;
    }

    /** Ships at random, along rows or columns, never on the same square. */
    Fleet deploy(int no, int side) {
        Fleet fleet = new Fleet();
        fleet.no = no;
        fleet.shot = new int[side * side];
        boolean[] taken = new boolean[side * side];
        for (int size : SHIPS) {
            Ship ship = null;
            while (ship == null) ship = berth(new Berth(random.nextInt(side * side), random.nextBoolean()), size, side, taken);
            fleet.ships.add(ship);
        }
        return fleet;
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
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("table", t.no);
        view.put("side", t.side);
        view.put("turn", t.turn);
        view.put("phase", t.phase);
        view.put("deadline", t.deadline);
        view.put("score", p.score);
        view.put("streak", p.streak);
        view.put("right", s.right);
        view.put("shells", s.shells);
        view.put("ready", s.ready);
        view.put("pet", s.pet);
        view.put("mine", Map.of("no", s.fleet.no, "ships", s.fleet.ships.stream().map(ship -> ship.cells).toList(), "shot", s.fleet.shot));
        view.put("rivals", rivals(t, s).stream().map(rival -> rival(room, rival)).toList());
        view.put("shots", t.shots);
        return view;
    }

    /** What anybody of the group may know of a rival. */
    private static Map<String, Object> rival(Room room, Seat rival) {
        Player player = room.players.get(rival.id);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", rival.id);
        view.put("name", player == null ? "" : player.displayName);
        view.put("online", player == null || room.connections.containsKey(rival.id));
        view.put("answered", rival.right != null);
        view.put("ready", rival.ready);
        view.put("score", player == null ? 0 : player.score);
        view.put("pet", rival.pet);
        view.put("no", rival.fleet.no);
        view.put("shot", rival.fleet.shot);
        // Only what is sunk: a ship still afloat never leaves the server.
        view.put("sunk", rival.fleet.ships.stream().filter(Ship::sunk).map(ship -> ship.cells).toList());
        return view;
    }
}
