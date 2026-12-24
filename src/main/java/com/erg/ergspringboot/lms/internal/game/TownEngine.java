package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameEngine.Grader;
import com.erg.ergspringboot.lms.internal.game.GameModel.AnswerRecord;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Card;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Kind;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Tile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the TOWN game (Phố Tri Thức): the players of a group sit at one table and take turns. A turn is a roll,
 * a walk, and one question the whole table answers; what the player whose turn it is answered decides the square
 * (buy, rent, fee, duel), and a right answer charges anybody's energy. The server decides everything; clients only
 * show a table and send what their player chose.
 *
 * <p>No I/O. Times inside a table are on the game clock ({@code now - room.clockZero}), which stands still while
 * the room is paused, so no deadline needs moving. The caller holds the room lock.
 */
public final class TownEngine {

    static final int START_CASH = 800;
    static final int SALARY = 150;
    static final int BONUS = 50;
    static final int DUEL = 100;
    static final int OWNER_BONUS = 30;
    static final int ORAL_FINE = 30;
    /** Paid at the start of a turn to a player who owns less than this: nobody is ever out of the game. */
    static final int RELIEF = 100;
    static final int MAX_ENERGY = 3;
    static final int SHIELD_COST = 2;
    static final int MAX_LEVEL = 3;
    static final int MIN_RAISE = 10;
    static final long ROLL_MS = 10_000;
    /** A player who is not connected rolls at once, so the table does not wait for an empty chair. */
    static final long AWAY_MS = 1_500;
    static final long ROLLED_MS = 5_000;
    static final long FLY_MS = 8_000;
    static final long ANSWER_MS = 20_000;
    static final long RESULT_MS = 4_000;
    static final long AUCTION_MS = 10_000;
    static final long BID_EXTENDS_MS = 4_000;
    /** However the bids go, an auction is over after this long: the others wait for their turn. */
    static final long AUCTION_MAX_MS = 30_000;
    static final long BELL_EVERY_MS = 180_000;
    static final long BELL_LASTS_MS = 50_000;
    /** GOLD: salary and bonus doubled. MARKET: upgrades at half price. ORAL: a wrong answer costs a fine. */
    static final List<String> BELLS = List.of("GOLD", "MARKET", "ORAL");
    private static final int MAX_EVENTS = 16;
    /** Rent per level, in halves of the base rent (a fifth of the price). */
    private static final int[] RENT_HALVES = {2, 5, 10};

    /** Public mutable fields on purpose, as in {@link GameModel}: Jackson snapshots them with the room. */
    public static class Seat {
        public String id;
        public int pos;
        public int cash;
        public int energy;
        /** Bought with energy: the next rent costs nothing. */
        public boolean shield;
        /** How the player's pet looks, as their client said; only shown, never part of a rule. */
        public String pet = "";
        public int petStage;
    }

    public static class Plot {
        public String owner;
        public int level = 1;
    }

    /** The question of this turn. */
    public static class Ask {
        /** Index in {@link Room#questions}. */
        public int question;
        /** BUY, RENT, UPGRADE, FEE, DUEL or BONUS. */
        public String purpose;
        public int tile;
        /** The piece is still walking until then. */
        public long startsAt;
        public long deadline;
        public Map<String, Boolean> marks = new LinkedHashMap<>();
        /** DUEL: whom the player is up against. */
        public String rival;
    }

    public static class Auction {
        public int tile;
        public int bid;
        public String bidder;
        public long deadline;
        /** No bid moves the end past this. */
        public long latest;
    }

    public static class Table {
        public int no;
        public List<String> order = new ArrayList<>();
        public int turn;
        public int turnNo = 1;
        /** ROLL, ROLLED, FLY, QUESTION, RESULT or AUCTION. */
        public String phase = "ROLL";
        public long deadline;
        public int[] dice = {0, 0};
        public boolean rerolled;
        /** Extra turns in a row from doubles. */
        public int doubles;
        public Map<String, Seat> seats = new LinkedHashMap<>();
        public Map<Integer, Plot> plots = new LinkedHashMap<>();
        public Ask ask;
        public Auction auction;
        /** A square nobody bought in this turn: it goes to auction after the result was shown. */
        public int unsold = -1;
        public List<Integer> queue = new ArrayList<>();
        public String bell = "";
        public List<Map<String, Object>> events = new ArrayList<>();
        public long eventSeq;
        public transient boolean dirty;
    }

    private final Grader grader;
    private final RandomGenerator random;

    public TownEngine(Grader grader, RandomGenerator random) {
        this.grader = grader;
        this.random = random;
    }

    // ---- time ----------------------------------------------------------------------------------------------

    /** Which school bell rings at this moment of the game clock; empty for none. */
    static String bell(long clock) {
        long round = clock / BELL_EVERY_MS;
        return round >= 1 && clock % BELL_EVERY_MS < BELL_LASTS_MS ? BELLS.get((int) ((round - 1) % BELLS.size())) : "";
    }

    /** Seats the players and moves every table whose time is up. Call on every tick of a running room. */
    public void tick(Room room, long now) {
        if (room.status != Status.RUNNING) return;
        long clock = now - room.clockZero;
        seat(room, clock);
        String bell = bell(clock);
        for (Table table : room.town.values()) {
            if (!bell.equals(table.bell)) {
                table.bell = bell;
                if (!bell.isEmpty()) event(table, "bell", Map.of("kind", bell));
                touch(room, table);
            }
            // A few steps at most per tick: an empty chair rolls and walks in one go.
            for (int step = 0; step < 4 && clock >= table.deadline; step++) {
                advance(room, table, clock);
                touch(room, table);
            }
        }
    }

    /** Every player of a group gets a chair at the group's table; who comes late sits down last. */
    private void seat(Room room, long clock) {
        for (Player p : room.players.values()) {
            if (p.team == 0) continue;
            Table table = room.town.get(p.team);
            if (table == null) {
                table = new Table();
                table.no = p.team;
                table.deadline = clock + ROLL_MS;
                room.town.put(p.team, table);
            }
            if (table.seats.containsKey(p.userId)) continue;
            Seat seat = new Seat();
            seat.id = p.userId;
            seat.cash = START_CASH;
            table.seats.put(p.userId, seat);
            table.order.add(p.userId);
            touch(room, table);
        }
    }

    private void advance(Room room, Table t, long clock) {
        switch (t.phase) {
            case "ROLL" -> roll(room, t, clock);
            case "ROLLED" -> move(room, t, t.dice[0] + t.dice[1], clock);
            case "FLY" -> ask(room, t, "BONUS", active(t).pos, clock, 0);
            case "QUESTION" -> resolve(room, t, clock);
            case "RESULT" -> afterResult(room, t, clock);
            case "AUCTION" -> closeAuction(room, t, clock);
            default -> nextTurn(room, t, clock);
        }
    }

    // ---- what a player sends -------------------------------------------------------------------------------

    public void roll(Room room, Player player, long now) {
        Table t = myTurn(room, player, "ROLL");
        roll(room, t, now - room.clockZero);
        touch(room, t);
    }

    /** Energy buys one more throw of the dice. */
    public void reroll(Room room, Player player, long now) {
        Table t = myTurn(room, player, "ROLLED");
        Seat seat = active(t);
        if (t.rerolled || seat.energy < 1) throw new GameException("NO_ENERGY", "No second throw left");
        seat.energy--;
        t.rerolled = true;
        roll(room, t, now - room.clockZero);
        touch(room, t);
    }

    /** Walks the thrown number; energy moves the piece up to three squares further or less. */
    public void go(Room room, Player player, int nudge, long now) {
        Table t = myTurn(room, player, "ROLLED");
        Seat seat = active(t);
        if (nudge < -3 || nudge > 3) throw new GameException("BAD_MOVE", "Three squares at most");
        if (nudge != 0) {
            if (seat.energy < 1) throw new GameException("NO_ENERGY", "Not enough energy");
            seat.energy--;
        }
        move(room, t, Math.max(1, t.dice[0] + t.dice[1] + nudge), now - room.clockZero);
        touch(room, t);
    }

    /** Before walking: energy for a shield that pays the next rent. */
    public void shield(Room room, Player player) {
        Table t = table(room, player);
        Seat seat = active(t);
        boolean mine = seat.id.equals(player.userId) && (t.phase.equals("ROLL") || t.phase.equals("ROLLED"));
        if (!mine) throw new GameException("NOT_YOUR_TURN", "Not your turn");
        if (seat.shield || seat.energy < SHIELD_COST) throw new GameException("NO_ENERGY", "Not enough energy");
        seat.energy -= SHIELD_COST;
        seat.shield = true;
        touch(room, t);
    }

    /** From the express bus: to any other square, which then counts as landed on. */
    public void fly(Room room, Player player, int tile, long now) {
        Table t = myTurn(room, player, "FLY");
        if (tile < 0 || tile >= TownBoard.SIZE || tile == TownBoard.EXPRESS) throw new GameException("BAD_MOVE", "No such square");
        Seat seat = active(t);
        seat.pos = tile;
        event(t, "flew", Map.of("by", seat.id, "to", tile));
        land(room, t, now - room.clockZero, 900);
        touch(room, t);
    }

    /** Grades the answer to the table's question; returns what the player is told about it. */
    public Map<String, Object> answer(Room room, Player player, Object raw, long now) {
        Table t = table(room, player);
        long clock = now - room.clockZero;
        if (room.status != Status.RUNNING || !t.phase.equals("QUESTION") || t.ask.marks.containsKey(player.userId)) {
            throw new GameException("NOT_CURRENT_QUESTION", "No question to answer now");
        }
        Question q = room.questions.get(t.ask.question);
        boolean correct = Boolean.TRUE.equals(grader.grade(q.kind, raw, q.answerKey, q.points).correct());
        record(room, player, t.ask.question, q, correct, clock - t.ask.startsAt);
        t.ask.marks.put(player.userId, correct);
        Seat seat = t.seats.get(player.userId);
        if (correct) seat.energy = Math.min(MAX_ENERGY, seat.energy + 1);
        // Nobody waits for a chair that is empty.
        boolean all = t.seats.keySet().stream().allMatch(id -> t.ask.marks.containsKey(id) || !online(room, id));
        if (all) resolve(room, t, clock);
        touch(room, t);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("questionId", q.id);
        result.put("correct", correct);
        result.put("correctAnswer", correct || room.rules.showSolution() ? q.answerKey : null);
        result.put("solution", room.rules.showSolution() ? solution(q, correct) : "");
        return result;
    }

    public void bid(Room room, Player player, int amount, long now) {
        Table t = table(room, player);
        Auction a = t.auction;
        if (!t.phase.equals("AUCTION") || a == null) throw new GameException("NO_AUCTION", "Nothing is for sale now");
        Seat seat = t.seats.get(player.userId);
        int least = a.bidder == null ? a.bid : a.bid + MIN_RAISE;
        if (amount < least || amount > seat.cash) throw new GameException("BAD_BID", "The bid is too low or more than you have");
        a.bid = amount;
        a.bidder = seat.id;
        a.deadline = Math.min(a.latest, Math.max(a.deadline, now - room.clockZero + BID_EXTENDS_MS));
        t.deadline = a.deadline;
        touch(room, t);
    }

    /** Any time but in an auction, and not on the square a question is being asked about. */
    public void upgrade(Room room, Player player, int tile) {
        Table t = table(room, player);
        Plot plot = t.plots.get(tile);
        boolean mine = plot != null && plot.owner.equals(player.userId) && TownBoard.tile(tile).kind() == Kind.PLOT;
        if (room.status != Status.RUNNING || !mine || plot.level >= MAX_LEVEL || t.phase.equals("AUCTION") || (t.ask != null && t.ask.tile == tile)) {
            throw new GameException("BAD_UPGRADE", "This square cannot be upgraded now");
        }
        Seat seat = t.seats.get(player.userId);
        int cost = upgradeCost(t, tile);
        if (seat.cash < cost) throw new GameException("NO_MONEY", "Not enough money");
        seat.cash -= cost;
        plot.level++;
        event(t, "upgraded", Map.of("by", seat.id, "tile", tile, "level", plot.level));
        touch(room, t);
    }

    /** The look of the player's pet, for the others at the table to see. */
    public void pet(Room room, Player player, String species, int stage) {
        Table t = room.town.get(player.team);
        Seat seat = t == null ? null : t.seats.get(player.userId);
        if (seat == null || !species.matches("[a-z0-9]{1,24}") || stage < 1 || stage > 6) return;
        seat.pet = species;
        seat.petStage = stage;
        touch(room, t);
    }

    // ---- a turn --------------------------------------------------------------------------------------------

    private void roll(Room room, Table t, long clock) {
        Seat seat = active(t);
        t.dice = new int[] {1 + random.nextInt(6), 1 + random.nextInt(6)};
        event(t, "rolled", Map.of("by", seat.id, "dice", List.of(t.dice[0], t.dice[1])));
        // Only a player who can spend energy gets a moment to think about it.
        if (seat.energy >= 1 && online(room, seat.id)) {
            t.phase = "ROLLED";
            t.deadline = clock + ROLLED_MS;
        } else {
            move(room, t, t.dice[0] + t.dice[1], clock);
        }
    }

    private void move(Room room, Table t, int steps, long clock) {
        Seat seat = active(t);
        int from = seat.pos;
        seat.pos = (from + steps) % TownBoard.SIZE;
        event(t, "moved", Map.of("by", seat.id, "from", from, "to", seat.pos));
        if (from + steps >= TownBoard.SIZE) salary(t, seat);
        land(room, t, clock, Math.min(3_000, 600 + steps * 190L));
    }

    private void salary(Table t, Seat seat) {
        int amount = SALARY * (t.bell.equals("GOLD") ? 2 : 1);
        seat.cash += amount;
        event(t, "salary", Map.of("by", seat.id, "amount", amount));
    }

    /** The piece arrives: every square ends in a question for the table, the express bus first lets the player choose. */
    private void land(Room room, Table t, long clock, long walkMs) {
        Seat seat = active(t);
        Tile at = TownBoard.tile(seat.pos);
        switch (at.kind()) {
            case EXPRESS -> {
                t.phase = "FLY";
                t.deadline = clock + walkMs + FLY_MS;
            }
            case BOX -> {
                card(t, seat);
                ask(room, t, "BONUS", seat.pos, clock, walkMs);
            }
            case CANTEEN -> {
                seat.energy = MAX_ENERGY;
                event(t, "canteen", Map.of("by", seat.id));
                ask(room, t, "BONUS", seat.pos, clock, walkMs);
            }
            case FEE -> ask(room, t, "FEE", seat.pos, clock, walkMs);
            case STAGE -> ask(room, t, t.seats.size() > 1 ? "DUEL" : "BONUS", seat.pos, clock, walkMs);
            case PLOT, BUS -> {
                Plot plot = t.plots.get(seat.pos);
                String purpose = plot == null ? "BUY" : !plot.owner.equals(seat.id) ? "RENT"
                        : at.kind() == Kind.PLOT && plot.level < MAX_LEVEL ? "UPGRADE" : "BONUS";
                ask(room, t, purpose, seat.pos, clock, walkMs);
            }
            default -> ask(room, t, "BONUS", seat.pos, clock, walkMs);
        }
    }

    private void card(Table t, Seat seat) {
        int index = random.nextInt(TownBoard.CARDS.size());
        Card card = TownBoard.CARDS.get(index);
        event(t, "card", Map.of("by", seat.id, "card", index));
        if (card.cash() > 0) seat.cash += card.cash();
        if (card.cash() < 0) pay(t, seat, null, -card.cash());
        for (Seat other : t.seats.values()) {
            if (other == seat || card.fromEach() == 0) continue;
            if (card.fromEach() > 0) pay(t, other, seat, card.fromEach());
            else pay(t, seat, other, -card.fromEach());
        }
        seat.energy = Math.min(MAX_ENERGY, seat.energy + card.energy());
        if (card.toGate()) {
            seat.pos = 0;
            salary(t, seat);
        }
    }

    private void ask(Room room, Table t, String purpose, int tile, long clock, long walkMs) {
        if (t.queue.isEmpty()) {
            for (int i = 0; i < room.questions.size(); i++) t.queue.add(i);
            Collections.shuffle(t.queue, random);
        }
        Ask ask = new Ask();
        ask.question = t.queue.remove(0);
        ask.purpose = purpose;
        ask.tile = tile;
        ask.startsAt = clock + walkMs;
        ask.deadline = ask.startsAt + ANSWER_MS;
        if (purpose.equals("DUEL")) {
            Seat me = active(t);
            ask.rival = t.seats.values().stream().filter(s -> s != me).max(Comparator.comparingInt(s -> worth(t, s))).map(s -> s.id).orElse(null);
        }
        t.ask = ask;
        t.phase = "QUESTION";
        t.deadline = ask.deadline;
    }

    /** Everybody answered or the time is up: the answer of the player whose turn it is decides the square. */
    private void resolve(Room room, Table t, long clock) {
        Seat seat = active(t);
        Ask ask = t.ask;
        boolean right = right(ask, seat.id);
        Tile at = TownBoard.tile(ask.tile);
        switch (ask.purpose) {
            case "BUY" -> {
                if (right && seat.cash >= at.price()) {
                    seat.cash -= at.price();
                    own(t, ask.tile, seat);
                    event(t, "bought", Map.of("by", seat.id, "tile", ask.tile, "price", at.price()));
                } else {
                    t.unsold = ask.tile;
                    event(t, "nobuy", Map.of("by", seat.id, "tile", ask.tile));
                }
            }
            case "RENT" -> {
                Seat owner = t.seats.get(t.plots.get(ask.tile).owner);
                if (seat.shield) {
                    seat.shield = false;
                    event(t, "shielded", Map.of("by", seat.id, "tile", ask.tile));
                } else {
                    int due = rent(t, ask.tile) / (right ? 2 : 1);
                    int paid = pay(t, seat, owner, due);
                    event(t, "rent", Map.of("by", seat.id, "to", owner.id, "tile", ask.tile, "amount", paid, "half", right));
                }
                if (right(ask, owner.id)) {
                    owner.cash += OWNER_BONUS;
                    event(t, "ownerBonus", Map.of("by", owner.id, "amount", OWNER_BONUS));
                }
            }
            case "UPGRADE" -> {
                Plot plot = t.plots.get(ask.tile);
                int cost = upgradeCost(t, ask.tile);
                if (right && plot.level < MAX_LEVEL && seat.cash >= cost) {
                    seat.cash -= cost;
                    plot.level++;
                    event(t, "upgraded", Map.of("by", seat.id, "tile", ask.tile, "level", plot.level));
                }
            }
            case "FEE" -> {
                if (right) event(t, "feeFree", Map.of("by", seat.id));
                else event(t, "fee", Map.of("by", seat.id, "amount", pay(t, seat, null, at.price())));
            }
            case "DUEL" -> {
                Seat rival = t.seats.get(ask.rival);
                boolean rivalRight = right(ask, rival.id);
                Seat winner = right == rivalRight ? null : right ? seat : rival;
                int amount = winner == null ? 0 : pay(t, winner == seat ? rival : seat, winner, DUEL);
                event(t, "duel", Map.of("by", seat.id, "rival", rival.id, "winner", winner == null ? "" : winner.id, "amount", amount));
            }
            default -> {
                if (right) {
                    int amount = BONUS * (t.bell.equals("GOLD") ? 2 : 1);
                    seat.cash += amount;
                    event(t, "bonus", Map.of("by", seat.id, "amount", amount));
                }
            }
        }
        if (t.bell.equals("ORAL")) {
            List<String> fined = new ArrayList<>();
            for (Seat each : t.seats.values()) {
                if (!Boolean.FALSE.equals(ask.marks.get(each.id)) || each.cash == 0) continue;
                each.cash -= Math.min(each.cash, ORAL_FINE);
                fined.add(each.id);
            }
            if (!fined.isEmpty()) event(t, "oral", Map.of("ids", fined, "amount", ORAL_FINE));
        }
        t.phase = "RESULT";
        t.deadline = clock + RESULT_MS;
    }

    private void afterResult(Room room, Table t, long clock) {
        int tile = t.unsold;
        t.unsold = -1;
        t.ask = null;
        if (tile < 0 || t.seats.size() < 2) {
            nextTurn(room, t, clock);
            return;
        }
        Auction auction = new Auction();
        auction.tile = tile;
        auction.bid = TownBoard.tile(tile).price() / 2;
        auction.deadline = clock + AUCTION_MS;
        auction.latest = clock + AUCTION_MAX_MS;
        t.auction = auction;
        t.phase = "AUCTION";
        t.deadline = auction.deadline;
    }

    private void closeAuction(Room room, Table t, long clock) {
        Auction a = t.auction;
        Seat winner = a.bidder == null ? null : t.seats.get(a.bidder);
        // The money may be gone since the bid: rent was not due meanwhile, but an upgrade could have been bought.
        if (winner != null && winner.cash >= a.bid) {
            winner.cash -= a.bid;
            own(t, a.tile, winner);
            event(t, "auctioned", Map.of("by", winner.id, "tile", a.tile, "price", a.bid));
        } else {
            event(t, "unsold", Map.of("tile", a.tile));
        }
        nextTurn(room, t, clock);
    }

    private void nextTurn(Room room, Table t, long clock) {
        boolean again = t.dice[0] == t.dice[1] && t.dice[0] > 0 && t.doubles < 2;
        if (again) {
            t.doubles++;
        } else {
            t.doubles = 0;
            t.turn = (t.turn + 1) % t.order.size();
        }
        t.turnNo++;
        t.rerolled = false;
        t.ask = null;
        t.auction = null;
        Seat seat = active(t);
        if (worth(t, seat) < RELIEF) {
            seat.cash += RELIEF;
            event(t, "relief", Map.of("by", seat.id, "amount", RELIEF));
        }
        t.phase = "ROLL";
        t.deadline = clock + (online(room, seat.id) ? ROLL_MS : AWAY_MS);
    }

    // ---- money ---------------------------------------------------------------------------------------------

    private static void own(Table t, int tile, Seat seat) {
        Plot plot = new Plot();
        plot.owner = seat.id;
        t.plots.put(tile, plot);
    }

    /** What standing on somebody's square costs: more with every level, double with the whole group, per bus stop owned. */
    static int rent(Table t, int tile) {
        Plot plot = t.plots.get(tile);
        Tile at = TownBoard.tile(tile);
        if (at.kind() == Kind.BUS) {
            return 40 * (int) t.plots.entrySet().stream()
                    .filter(e -> TownBoard.tile(e.getKey()).kind() == Kind.BUS && e.getValue().owner.equals(plot.owner)).count();
        }
        int base = at.price() / 5 * RENT_HALVES[plot.level - 1] / 2;
        boolean whole = true;
        for (int i = 0; i < TownBoard.SIZE; i++) {
            if (TownBoard.tile(i).group() != at.group()) continue;
            Plot other = t.plots.get(i);
            whole &= other != null && other.owner.equals(plot.owner);
        }
        return whole ? base * 2 : base;
    }

    private static int upgradeCost(Table t, int tile) {
        return TownBoard.tile(tile).price() / (t.bell.equals("MARKET") ? 4 : 2);
    }

    /** Everything a player has, counted in money: this is the score. */
    static int worth(Table t, Seat seat) {
        int worth = seat.cash;
        for (Map.Entry<Integer, Plot> owned : t.plots.entrySet()) {
            if (!owned.getValue().owner.equals(seat.id)) continue;
            int price = TownBoard.tile(owned.getKey()).price();
            worth += price + (owned.getValue().level - 1) * price / 2;
        }
        return worth;
    }

    /**
     * Moves money to another player, or to the bank when {@code to} is null. Who cannot pay sells: a level first,
     * then the square, the cheapest first, for half of what it cost. Returns what was really paid.
     */
    private int pay(Table t, Seat from, Seat to, int amount) {
        from.cash -= amount;
        while (from.cash < 0) {
            Integer cheapest = t.plots.entrySet().stream().filter(e -> e.getValue().owner.equals(from.id)).map(Map.Entry::getKey)
                    .min(Comparator.comparingInt(tile -> TownBoard.tile(tile).price())).orElse(null);
            if (cheapest == null) break;
            Plot plot = t.plots.get(cheapest);
            int price = TownBoard.tile(cheapest).price();
            if (plot.level > 1) {
                plot.level--;
                from.cash += price / 4;
            } else {
                t.plots.remove(cheapest);
                from.cash += price / 2;
            }
            event(t, "sold", Map.of("by", from.id, "tile", cheapest, "level", t.plots.containsKey(cheapest) ? plot.level : 0));
        }
        int paid = amount + Math.min(0, from.cash);
        from.cash = Math.max(0, from.cash);
        if (to != null) to.cash += paid;
        return paid;
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private static Seat active(Table t) {
        return t.seats.get(t.order.get(t.turn));
    }

    private static boolean right(Ask ask, String id) {
        return Boolean.TRUE.equals(ask.marks.get(id));
    }

    private static boolean online(Room room, String id) {
        return room.connections.containsKey(id);
    }

    private static Table table(Room room, Player player) {
        Table t = room.town.get(player.team);
        if (t == null || !t.seats.containsKey(player.userId)) throw new GameException("NO_TABLE", "You are not at a table");
        return t;
    }

    private static Table myTurn(Room room, Player player, String phase) {
        Table t = table(room, player);
        if (room.status != Status.RUNNING || !t.phase.equals(phase) || !active(t).id.equals(player.userId)) {
            throw new GameException("NOT_YOUR_TURN", "Not your turn");
        }
        return t;
    }

    private static void event(Table t, String type, Map<String, Object> what) {
        Map<String, Object> event = new LinkedHashMap<>(what);
        event.put("type", type);
        event.put("seq", ++t.eventSeq);
        t.events.add(event);
        if (t.events.size() > MAX_EVENTS) t.events.remove(0);
    }

    /** The table changed: its members get it again, and the scores follow what the players own. */
    private static void touch(Room room, Table t) {
        t.dirty = true;
        for (Seat seat : t.seats.values()) {
            Player p = room.players.get(seat.id);
            if (p == null) continue;
            p.score = worth(t, seat);
            p.value = p.score;
            p.lives = (int) Math.min(9, t.plots.values().stream().filter(plot -> plot.owner.equals(seat.id)).count());
        }
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** The same bookkeeping as an answer in the other games, so the teacher's statistics and the results are whole. */
    private static void record(Room room, Player player, int index, Question q, boolean correct, long answeredMs) {
        int attempt = player.attempts.merge(index, 1, Integer::sum);
        player.answered++;
        player.log.add(new AnswerRecord(q.id, attempt, correct, (int) Math.clamp(answeredMs, 0, Integer.MAX_VALUE)));
        int[] stats = room.questionStats.computeIfAbsent(q.id, k -> new int[2]);
        stats[0]++;
        if (correct) {
            player.correct++;
            player.streak++;
            player.longestStreak = Math.max(player.longestStreak, player.streak);
        } else {
            stats[1]++;
            player.streak = 0;
            player.everWrong.add(index);
        }
    }

    private static String solution(Question q, boolean correct) {
        String first = correct ? q.solutionCorrect : q.solutionIncorrect;
        String second = correct ? q.solutionIncorrect : q.solutionCorrect;
        return first != null && !first.isBlank() ? first : second == null ? "" : second;
    }

    // ---- what clients get ----------------------------------------------------------------------------------

    /** The whole table as its members see it. Who answered right is told only once the question is closed. */
    static Map<String, Object> view(Room room, Table t, long now) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("no", t.no);
        view.put("turnNo", t.turnNo);
        view.put("active", t.order.get(t.turn));
        view.put("phase", t.phase);
        view.put("clock", now - room.clockZero);
        view.put("deadline", t.deadline);
        view.put("dice", List.of(t.dice[0], t.dice[1]));
        view.put("rerolled", t.rerolled);
        List<Map<String, Object>> seats = new ArrayList<>();
        for (String id : t.order) {
            Seat seat = t.seats.get(id);
            Player p = room.players.get(id);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("name", p == null ? "" : p.displayName);
            row.put("pos", seat.pos);
            row.put("cash", seat.cash);
            row.put("worth", worth(t, seat));
            row.put("energy", seat.energy);
            row.put("shield", seat.shield);
            row.put("pet", seat.pet);
            row.put("petStage", seat.petStage);
            row.put("online", online(room, id));
            seats.add(row);
        }
        view.put("seats", seats);
        Map<String, Object> plots = new LinkedHashMap<>();
        t.plots.forEach((tile, plot) -> plots.put(String.valueOf(tile), Map.of("owner", plot.owner, "level", plot.level, "rent", rent(t, tile))));
        view.put("plots", plots);
        if (t.ask != null) {
            Map<String, Object> ask = new LinkedHashMap<>();
            ask.put("purpose", t.ask.purpose);
            ask.put("tile", t.ask.tile);
            ask.put("startsAt", t.ask.startsAt);
            ask.put("deadline", t.ask.deadline);
            ask.put("rival", t.ask.rival);
            ask.put("answered", List.copyOf(t.ask.marks.keySet()));
            if (t.phase.equals("RESULT")) ask.put("marks", Map.copyOf(t.ask.marks));
            else ask.put("question", room.questions.get(t.ask.question).payload);
            view.put("ask", ask);
        }
        if (t.auction != null) {
            Map<String, Object> auction = new LinkedHashMap<>();
            auction.put("tile", t.auction.tile);
            auction.put("bid", t.auction.bid);
            auction.put("bidder", t.auction.bidder);
            auction.put("deadline", t.auction.deadline);
            view.put("auction", auction);
        }
        if (!t.bell.isEmpty()) {
            long clock = now - room.clockZero;
            view.put("bell", Map.of("kind", t.bell, "until", clock - clock % BELL_EVERY_MS + BELL_LASTS_MS));
        }
        view.put("events", List.copyOf(t.events));
        return view;
    }
}
