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
 * plays for themselves in a group of two to six. A player alone shoots the server's fleet.
 *
 * <p>A group goes through the ten {@link SeaLevels} at its own pace: after {@link #LEVEL_TURNS} turns, or as soon as a
 * fleet is all sunk, everybody places new ships on the sea of the next level (PLACE again). The last level goes on until
 * the time is up; there a fleet that is all sunk is replaced at the next turn, placed by the server.
 *
 * <p>Deadlines are on the game clock ({@code now - room.clockZero}), which stands still while the room is paused.
 * {@code games/SEA.json} declares a progress of zero only so that the host gets the {@code players} message: what a
 * client reports gains nothing, and {@link #advance} overwrites it.
 */
final class SeaEngine {

    static final String TYPE = "SEA";
    /** The first time there is the handling to learn. */
    static final long PLACE_MS = 60_000;
    static final long PLACE_AGAIN_MS = 25_000;
    static final int LEVEL_TURNS = 3;
    /** With less time than this left in the match, the group stays where it is: placing ships for nothing is no fun. */
    static final long LEVEL_WORTH_MS = 45_000;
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
    static final int CHEST_POINTS = 80;
    /** For whoever of the group got the most points in a level. */
    static final int LEVEL_POINTS = 100;
    /** Shells a turn that hits can bring back, where the level does so. */
    static final int AGAIN = 2;
    static final int BIG = 2;
    static final int RADAR = 3;
    static final int MISS = 1;
    static final int HIT = 2;
    static final int ROCK = 3;
    static final int CHEST = 4;
    /** Who "fired" the lightning. */
    static final String LIGHTNING = "lightning";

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
        /** Per square, row by row: 0 not shot, {@link #MISS}, {@link #HIT}, {@link #CHEST} found, or a {@link #ROCK}. */
        public int[] shot;
        /** Squares with a treasure nobody found yet. */
        public List<Integer> chests = new ArrayList<>();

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
        /** Shells that hits brought back this turn. */
        public int again;
        public int radars;
        public int bigShells;
        /** What the radar told this player, and nobody else. */
        public List<Scan> scans = new ArrayList<>();
        /** The player's points when the level began. */
        public int levelBase;
    }

    /** {@code count} ship squares, hit or not, in the 3 x 3 from {@code cell} on; {@code no} is the fleet looked at. */
    public record Scan(String to, int no, int cell, int count) { }

    /** A shell of this turn, for everybody of the group to see. */
    public record Shot(String by, String to, int cell, boolean hit, boolean sunk, boolean chest) { }

    public static class Table {
        public int no;
        public int side;
        /** Squares by which the seas of this group are wider than those of a group of two. */
        public int wider;
        public int level = 1;
        /** Turns played in this level. */
        public int played;
        public List<Integer> rocks = new ArrayList<>();
        /** Who got the most points in the level before. */
        public List<String> champions = new ArrayList<>();
        public List<String> order = new ArrayList<>();
        public Map<String, Seat> seats = new LinkedHashMap<>();
        /** The server's fleet, shot at by a player who is alone. */
        public Seat ghost;
        public int turn;
        /** Empty before the start, then for every level PLACE once, and ASK, FIRE and SHOW in turns. */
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
                created.wider = Math.clamp(members - 2, 0, 4);
                chart(created);
                return created;
            });
            if (t.seats.containsKey(p.userId)) continue;
            Seat seat = seat(t, p.userId);
            seat.base = p.answered;
            seat.levelBase = p.score;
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
                p.stage = t.level;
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
                            s.shells = SHELLS + SeaLevels.of(t.level).bonus() + (p.streak >= STREAK ? 1 : 0);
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
                if (clock < t.deadline) return;
                boolean down = t.seats.values().stream().anyMatch(s -> s.fleet.down()) || t.ghost != null && t.ghost.fleet.down();
                boolean time = room.endsAt - room.clockZero - clock >= LEVEL_WORTH_MS;
                if (t.level < SeaLevels.LAST && time && (down || t.played >= LEVEL_TURNS)) nextLevel(room, t, clock);
                else ask(room, t, clock);
            }
            default -> ask(room, t, clock);
        }
    }

    /** The sea of the table's level: how wide it is, and where its rocks are, the same for everybody. */
    private void chart(Table t) {
        SeaLevels.Level level = SeaLevels.of(t.level);
        t.side = level.side() + t.wider;
        t.rocks.clear();
        while (t.rocks.size() < level.rocks()) {
            int cell = random.nextInt(t.side * t.side);
            if (!t.rocks.contains(cell)) t.rocks.add(cell);
        }
    }

    private void nextLevel(Room room, Table t, long clock) {
        t.champions.clear();
        if (t.order.size() > 1) {
            int best = t.seats.values().stream().mapToInt(s -> room.players.get(s.id).score - s.levelBase).max().orElse(0);
            for (Seat s : t.seats.values()) {
                Player p = room.players.get(s.id);
                if (best <= 0 || p.score - s.levelBase < best) continue;
                t.champions.add(s.id);
                score(room, p, LEVEL_POINTS);
            }
        }
        t.level++;
        t.played = 0;
        t.shots.clear();
        chart(t);
        if (t.ghost != null) equip(t, t.ghost);
        for (Seat s : t.seats.values()) {
            equip(t, s);
            s.levelBase = room.players.get(s.id).score;
        }
        phase(t, "PLACE", clock + PLACE_AGAIN_MS);
    }

    /** A new fleet for the table's level, and what the level gives to every player. */
    private void equip(Table t, Seat s) {
        SeaLevels.Level level = SeaLevels.of(t.level);
        s.fleet = deploy(s.fleet == null ? 1 : s.fleet.no + 1, t);
        s.ready = false;
        s.right = null;
        s.shells = 0;
        s.radars = level.radars();
        s.bigShells = level.bigShells();
        s.scans.clear();
    }

    /** One square of every sea, but never the last one that keeps a fleet up. */
    private void lightning(Table t) {
        for (Seat s : t.seats.values()) {
            List<Integer> free = free(s.fleet);
            if (free.isEmpty()) continue;
            int cell = free.get(random.nextInt(free.size()));
            Ship ship = shipAt(s.fleet, cell);
            int left = s.fleet.ships.stream().mapToInt(one -> one.cells.length - one.hits).sum();
            if (ship != null && left == 1) continue;
            s.fleet.shot[cell] = ship == null ? MISS : HIT;
            if (ship != null) ship.hits++;
            t.shots.add(new Shot(LIGHTNING, s.id, cell, ship != null, ship != null && ship.sunk(), false));
        }
    }

    private void ask(Room room, Table t, long clock) {
        t.turn++;
        t.played++;
        t.shots.clear();
        if (t.ghost != null && t.ghost.fleet.down()) t.ghost.fleet = deploy(t.ghost.fleet.no + 1, t);
        if (SeaLevels.of(t.level).lightning()) lightning(t);
        for (Seat s : t.seats.values()) {
            if (s.fleet.down()) s.fleet = deploy(s.fleet.no + 1, t);
            s.right = null;
            s.shells = 0;
            s.again = 0;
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

    /** The ships of a player, longest first as in the level. May be sent again until the player is ready. */
    void place(Room room, Player player, List<Berth> berths, boolean ready) {
        Table t = running(room, player);
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || !"PLACE".equals(t.phase) || s.ready) throw new GameException("NOT_PLACING", "The ships are placed already");
        List<Integer> sizes = SeaLevels.of(t.level).ships();
        if (berths.size() != sizes.size()) throw new GameException("BAD_FLEET", "Every ship needs a place");
        Fleet fleet = new Fleet();
        fleet.no = s.fleet.no;
        boolean[] taken = water(fleet, t);
        for (int i = 0; i < sizes.size(); i++) {
            Ship ship = berth(berths.get(i), sizes.get(i), t.side, taken);
            if (ship == null) throw new GameException("BAD_FLEET", "A ship does not fit there");
            fleet.ships.add(ship);
        }
        hide(fleet, t, taken);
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

    /** One shell on one square of a rival's sea, or a big one on the 2 x 2 squares from {@code cell} on. */
    void fire(Room room, Player player, String target, int cell, boolean big) {
        Table t = running(room, player);
        Seat s = armed(t, player);
        Seat rival = target(t, s, target);
        if (big && s.bigShells <= 0) throw new GameException("NO_SHELL", "No big shell left");
        List<Integer> cells = area(cell, big ? BIG : 1, t.side).stream().filter(one -> rival.fleet.shot[one] == 0).toList();
        if (cells.isEmpty()) throw new GameException("BAD_CELL", "This square cannot be shot");
        s.shells--;
        if (big) s.bigShells--;
        for (int one : cells) if (!rival.fleet.down()) shoot(room, t, s, rival, one);
    }

    /** Counts the ship squares of a rival in the 3 x 3 from {@code cell} on. Takes no shell, and only this player hears of it. */
    void radar(Room room, Player player, String target, int cell) {
        Table t = running(room, player);
        Seat s = armed(t, player);
        Seat rival = target(t, s, target);
        if (s.radars <= 0) throw new GameException("NO_SHELL", "No radar left");
        List<Integer> cells = area(cell, RADAR, t.side);
        if (cells.isEmpty()) throw new GameException("BAD_CELL", "This square cannot be looked at");
        s.radars--;
        s.scans.add(new Scan(rival.id, rival.fleet.no, cell, (int) cells.stream().filter(one -> shipAt(rival.fleet, one) != null).count()));
        t.dirty = true;
        room.stateDirty = true;
    }

    private static Seat armed(Table t, Player player) {
        Seat s = t == null ? null : t.seats.get(player.userId);
        if (s == null || !"FIRE".equals(t.phase) || s.shells <= 0) throw new GameException("NO_SHELL", "No shell to fire now");
        return s;
    }

    private Seat target(Table t, Seat s, String target) {
        Seat rival = rivals(t, s).stream().filter(one -> one.id.equals(target)).findFirst().orElse(null);
        if (rival == null || rival.fleet.down()) throw new GameException("BAD_TARGET", "This sea cannot be shot at now");
        return rival;
    }

    /** The squares of a block {@code size} wide whose first one is {@code cell}; none when it leaves the sea. */
    private static List<Integer> area(int cell, int size, int side) {
        if (cell < 0 || cell >= side * side || cell % side + size > side || cell / side + size > side) return List.of();
        List<Integer> cells = new ArrayList<>();
        for (int row = 0; row < size; row++) for (int col = 0; col < size; col++) cells.add(cell + row * side + col);
        return cells;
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
        List<Integer> free = free(rival.fleet);
        s.shells--;
        shoot(room, t, s, rival, free.get(random.nextInt(free.size())));
    }

    private static List<Integer> free(Fleet fleet) {
        List<Integer> free = new ArrayList<>();
        for (int cell = 0; cell < fleet.shot.length; cell++) if (fleet.shot[cell] == 0) free.add(cell);
        return free;
    }

    private static Ship shipAt(Fleet fleet, int cell) {
        return fleet.ships.stream().filter(ship -> contains(ship.cells, cell)).findFirst().orElse(null);
    }

    private void shoot(Room room, Table t, Seat s, Seat rival, int cell) {
        Player p = room.players.get(s.id);
        SeaLevels.Level level = SeaLevels.of(t.level);
        Fleet fleet = rival.fleet;
        t.dirty = true;
        Ship ship = shipAt(fleet, cell);
        boolean chest = fleet.chests.remove((Object) cell);
        fleet.shot[cell] = ship != null ? HIT : chest ? CHEST : MISS;
        if (ship != null) ship.hits++;
        t.shots.add(new Shot(s.id, rival.id, cell, ship != null, ship != null && ship.sunk(), chest));
        if (chest) score(room, p, CHEST_POINTS);
        if (ship == null) return;
        if (level.again() && s.again < AGAIN) {
            s.again++;
            s.shells++;
        }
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
        score(room, p, points * level.times());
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
        equip(t, seat);
        return seat;
    }

    /** The ships of the table's level at random, along rows or columns, never on a rock or on each other. */
    private Fleet deploy(int no, Table t) {
        Fleet fleet = new Fleet();
        fleet.no = no;
        boolean[] taken = water(fleet, t);
        for (int size : SeaLevels.of(t.level).ships()) {
            Ship ship = null;
            while (ship == null) ship = berth(new Berth(random.nextInt(taken.length), random.nextBoolean()), size, t.side, taken);
            fleet.ships.add(ship);
        }
        hide(fleet, t, taken);
        return fleet;
    }

    /** Gives the fleet an empty sea with the rocks of the table; the squares no ship can take. */
    private static boolean[] water(Fleet fleet, Table t) {
        fleet.shot = new int[t.side * t.side];
        boolean[] taken = new boolean[fleet.shot.length];
        for (int rock : t.rocks) {
            fleet.shot[rock] = ROCK;
            taken[rock] = true;
        }
        return taken;
    }

    /** The treasures of the level, in water that no ship took. */
    private void hide(Fleet fleet, Table t, boolean[] taken) {
        while (fleet.chests.size() < SeaLevels.of(t.level).chests()) {
            int cell = random.nextInt(taken.length);
            if (taken[cell]) continue;
            taken[cell] = true;
            fleet.chests.add(cell);
        }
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
        view.put("level", t.level);
        view.put("sizes", SeaLevels.of(t.level).ships());
        // Zero: this level goes on until the time is up.
        view.put("turnsLeft", t.level == SeaLevels.LAST ? 0 : Math.max(1, LEVEL_TURNS - t.played + 1));
        view.put("champions", t.champions);
        view.put("turn", t.turn);
        view.put("phase", t.phase);
        view.put("deadline", t.deadline);
        view.put("score", p.score);
        view.put("streak", p.streak);
        view.put("right", s.right);
        view.put("shells", s.shells);
        view.put("radars", s.radars);
        view.put("bigShells", s.bigShells);
        view.put("scans", s.scans);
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
        view.put("down", rival.fleet.down());
        view.put("shot", rival.fleet.shot);
        // Only what is sunk: a ship still afloat never leaves the server.
        view.put("sunk", rival.fleet.ships.stream().filter(Ship::sunk).map(ship -> ship.cells).toList());
        return view;
    }
}
