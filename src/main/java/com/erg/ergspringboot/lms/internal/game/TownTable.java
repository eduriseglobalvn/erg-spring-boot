package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Kind;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Tile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * One table of the TOWN game: what is kept of it with the room, the sums read from it (rent, worth), how money moves,
 * and what its members are sent. Only {@link TownEngine} and its helpers change it.
 */
final class TownTable {

    private TownTable() {
    }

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

        /** In detention: does not roll and earns no rent. */
        public boolean detained;
        /** Rounds begun in detention; after {@link TownEngine#DETENTION_ROUNDS} the player is let out. */
        public int detainedRounds;
        /** Right answers in a row given in detention. */
        public int freeStreak;
        /** Wrong answers in a row outside of it. */
        public int wrongs;
        /** Of {@link TownBoard#HAND_CARDS}. */
        public List<String> hand = new ArrayList<>();
        public List<Debt> debts = new ArrayList<>();

        // ---- this round only ----
        public int[] dice = {0, 0};
        public boolean rolled;
        public boolean rerolled;
        /** The throw stands, with {@link #nudge}. */
        public boolean set;
        public int nudge;
        public boolean played;
        public boolean offered;
        /** Chooses where the express bus goes. */
        public boolean flying;
        /** Who gets this player's rents in this round. */
        public String collector;
        public Ask ask;
        public Deal deal;
    }

    public static class Plot {
        public String owner;
        public int level = 1;
    }

    /** What a player still owes after their last coin, until they have sold something. {@code to} null is the bank. */
    public static class Debt {
        public String to;
        public int amount;
    }

    /** A player's own question of this round. */
    public static class Ask {
        /** Index in {@link Room#questions}. */
        public int question;
        /** BUY, RENT, UPGRADE, FEE, DUEL (the stage), BONUS or JAIL. */
        public String purpose;
        public int tile;
        public long startsAt;
        public long deadline;
        public Boolean mark;
        public long answeredAt;
        /** Everybody else on the same square, with the same question: the fastest right answer beats them. */
        public List<String> with = new ArrayList<>();
        /** DUEL: whom the player is up against. */
        public String rival;
        /** JAIL: which question of this round it is, from 1. */
        public int no = 1;
    }

    public static class Auction {
        public int tile;
        public int bid;
        public String bidder;
        public long deadline;
        /** No bid moves the end past this. */
        public long latest;
    }

    /** A player's choice on the square they stand on, after the answers. */
    public static class Deal {
        /** BUILD (buy a free square or build higher on one's own) or TAKEOVER (a rival's square). */
        public String kind;
        public int tile;
        /** BUILD: how high the square is built now, 0 when it is still free. */
        public int level;
    }

    /** Squares and money one player offers another; negative money is asked for. */
    public static class Offer {
        public long id;
        public String from;
        public String to;
        public List<Integer> give = new ArrayList<>();
        public List<Integer> want = new ArrayList<>();
        public int cash;
        public long until;
    }

    public static class Table {
        public int no;
        public List<String> order = new ArrayList<>();
        public int round = 1;
        /** ROLL, ROLLED, WALK, QUESTION, RESULT, DEAL or AUCTION; the whole table is in it together. */
        public String phase = "ROLL";
        public long deadline;
        public Map<String, Seat> seats = new LinkedHashMap<>();
        public Map<Integer, Plot> plots = new LinkedHashMap<>();
        public Auction auction;
        /** Squares two players wanted and neither got: they go to auction, one after the other. */
        public List<Integer> forAuction = new ArrayList<>();
        public List<Offer> offers = new ArrayList<>();
        public List<Integer> queue = new ArrayList<>();
        public String bell = "";
        /** The last minutes: every rent is doubled. */
        public boolean rush;
        public List<Map<String, Object>> events = new ArrayList<>();
        public long eventSeq;
        public transient boolean dirty;
    }

    // ---- sums ----------------------------------------------------------------------------------------------

    /** Rent per level, in halves of the base rent (a fifth of the price). */
    private static final int[] RENT_HALVES = {2, 5, 10};

    /** What standing on somebody's square costs: more with every level, double with the whole group and in the last minutes, per bus stop owned. */
    static int rent(Table t, int tile) {
        Plot plot = t.plots.get(tile);
        Tile at = TownBoard.tile(tile);
        int rush = t.rush ? 2 : 1;
        if (at.kind() == Kind.BUS) {
            return rush * 40 * (int) t.plots.entrySet().stream()
                    .filter(e -> TownBoard.tile(e.getKey()).kind() == Kind.BUS && e.getValue().owner.equals(plot.owner)).count();
        }
        int base = at.price() / 5 * RENT_HALVES[plot.level - 1] / 2;
        return rush * (whole(t, tile, plot.owner) ? base * 2 : base);
    }

    /** Whether the player owns every other square of this one's group. */
    static boolean whole(Table t, int tile, String owner) {
        int group = TownBoard.tile(tile).group();
        return group > 0 && IntStream.range(0, TownBoard.SIZE).filter(i -> i != tile && TownBoard.tile(i).group() == group)
                .allMatch(i -> t.plots.containsKey(i) && t.plots.get(i).owner.equals(owner));
    }

    /** A tower needs the whole group; a bus stop is never built on. */
    static int maxLevel(Table t, int tile, String owner) {
        if (TownBoard.tile(tile).kind() != Kind.PLOT) return 1;
        return whole(t, tile, owner) ? TownEngine.MAX_LEVEL : TownEngine.MAX_LEVEL - 1;
    }

    static int upgradeCost(Table t, int tile) {
        return TownBoard.tile(tile).price() / (t.bell.equals("MARKET") ? 4 : 2);
    }

    static int value(Table t, int tile) {
        int price = TownBoard.tile(tile).price();
        return price + (t.plots.get(tile).level - 1) * price / 2;
    }

    /** Everything a player has, counted in money, less what they owe: this is the score. */
    static int worth(Table t, Seat seat) {
        int plots = t.plots.entrySet().stream().filter(e -> e.getValue().owner.equals(seat.id)).mapToInt(e -> value(t, e.getKey())).sum();
        return Math.max(0, seat.cash + plots - debt(seat));
    }

    static int debt(Seat seat) {
        return seat.debts.stream().mapToInt(d -> d.amount).sum();
    }

    static int bail(Table t, Seat seat) {
        return worth(t, seat) * TownEngine.BAIL_PERCENT / 100;
    }

    // ---- changes -------------------------------------------------------------------------------------------

    /** A round of four players tells about this much; a client that missed more only misses the story. */
    private static final int MAX_EVENTS = 48;

    static void event(Table t, String type, Map<String, Object> what) {
        Map<String, Object> event = new LinkedHashMap<>(what);
        event.put("type", type);
        event.put("seq", ++t.eventSeq);
        t.events.add(event);
        if (t.events.size() > MAX_EVENTS) t.events.remove(0);
    }

    static void own(Table t, int tile, Seat seat) {
        Plot plot = new Plot();
        plot.owner = seat.id;
        t.plots.put(tile, plot);
    }

    /**
     * Moves money to another player, or to the bank when {@code to} is null. What is missing becomes a debt when there
     * is something to sell, and is forgiven when there is nothing. Returns what was paid or is still owed.
     */
    static int pay(Table t, Seat from, Seat to, int amount) {
        int now = Math.min(from.cash, amount);
        from.cash -= now;
        if (to != null) to.cash += now;
        int missing = amount - now;
        if (missing == 0 || t.plots.values().stream().noneMatch(plot -> plot.owner.equals(from.id))) return now;
        Debt debt = new Debt();
        debt.to = to == null ? null : to.id;
        debt.amount = missing;
        from.debts.add(debt);
        return amount;
    }

    /** Pays what is owed out of what is in hand, the oldest debt first. */
    static void settle(Table t, Seat seat) {
        while (seat.cash > 0 && !seat.debts.isEmpty()) {
            Debt debt = seat.debts.getFirst();
            int part = Math.min(seat.cash, debt.amount);
            seat.cash -= part;
            debt.amount -= part;
            if (debt.to != null) t.seats.get(debt.to).cash += part;
            if (debt.amount == 0) seat.debts.removeFirst();
        }
    }

    /** Sells one level, or the square itself when nothing stands on it but a stall, for half of what it cost. */
    static void sell(Table t, Seat seat, int tile) {
        Plot plot = t.plots.get(tile);
        int price = TownBoard.tile(tile).price();
        boolean level = plot.level > 1;
        if (level) plot.level--;
        else t.plots.remove(tile);
        seat.cash += level ? price / 4 : price / 2;
        event(t, "sold", Map.of("by", seat.id, "tile", tile, "level", level ? plot.level : 0, "amount", level ? price / 4 : price / 2));
        settle(t, seat);
        forgive(t, seat);
    }

    /** For who did not choose: the cheapest go first. What is still owed after that is forgiven. */
    static void sellOut(Table t, Seat seat) {
        settle(t, seat);
        while (!seat.debts.isEmpty()) {
            Integer cheapest = t.plots.entrySet().stream().filter(e -> e.getValue().owner.equals(seat.id)).map(Map.Entry::getKey)
                    .min(Comparator.comparingInt(tile -> TownBoard.tile(tile).price())).orElse(null);
            if (cheapest == null) forgive(t, seat);
            else sell(t, seat, cheapest);
        }
    }

    private static void forgive(Table t, Seat seat) {
        if (seat.debts.isEmpty() || t.plots.values().stream().anyMatch(plot -> plot.owner.equals(seat.id))) return;
        event(t, "forgiven", Map.of("by", seat.id, "amount", debt(seat)));
        seat.debts.clear();
    }

    static boolean online(Room room, String id) {
        return room.connections.containsKey(id);
    }

    // ---- what clients get ----------------------------------------------------------------------------------

    /**
     * The table as one member sees it: everybody's place and money, but only their own question, hand and choices.
     * Who answered right is told only once the questions are closed.
     */
    static Map<String, Object> view(Room room, Table t, String me, long now) {
        Seat mine = t.seats.get(me);
        boolean closed = !t.phase.equals("WALK") && !t.phase.equals("QUESTION");
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("no", t.no);
        view.put("round", t.round);
        view.put("phase", t.phase);
        view.put("clock", now - room.clockZero);
        view.put("deadline", t.deadline);
        view.put("rush", t.rush);
        view.put("seats", t.order.stream().map(id -> row(room, t, t.seats.get(id), closed)).toList());
        Map<String, Object> plots = new LinkedHashMap<>();
        t.plots.forEach((tile, plot) -> plots.put(String.valueOf(tile), Map.of("owner", plot.owner, "level", plot.level, "rent", rent(t, tile))));
        view.put("plots", plots);
        view.put("hand", List.copyOf(mine.hand));
        view.put("played", mine.played);
        view.put("offered", mine.offered);
        view.put("rerolled", mine.rerolled);
        view.put("bail", bail(t, mine));
        if (mine.ask != null) {
            Map<String, Object> ask = new LinkedHashMap<>();
            ask.put("purpose", mine.ask.purpose);
            ask.put("tile", mine.ask.tile);
            ask.put("startsAt", mine.ask.startsAt);
            ask.put("deadline", mine.ask.deadline);
            ask.put("rival", mine.ask.rival);
            ask.put("with", List.copyOf(mine.ask.with));
            ask.put("no", mine.ask.no);
            ask.put("answered", mine.ask.mark != null);
            if (!closed) ask.put("question", room.questions.get(mine.ask.question).payload);
            view.put("ask", ask);
        }
        if (mine.deal != null && t.phase.equals("DEAL")) {
            view.put("deal", Map.of("kind", mine.deal.kind, "tile", mine.deal.tile, "level", mine.deal.level, "most", maxLevel(t, mine.deal.tile, me),
                    "step", upgradeCost(t, mine.deal.tile), "cost", TownDeals.takeover(t, mine.deal.tile)));
        }
        if (t.auction != null) {
            Map<String, Object> auction = new LinkedHashMap<>();
            auction.put("tile", t.auction.tile);
            auction.put("bid", t.auction.bid);
            auction.put("bidder", t.auction.bidder);
            auction.put("deadline", t.auction.deadline);
            view.put("auction", auction);
        }
        view.put("offers", t.offers.stream().filter(o -> o.from.equals(me) || o.to.equals(me)).map(o -> Map.of("id", o.id, "from", o.from,
                "to", o.to, "give", o.give, "want", o.want, "cash", o.cash, "until", o.until)).toList());
        if (!t.bell.isEmpty()) {
            long clock = now - room.clockZero;
            view.put("bell", Map.of("kind", t.bell, "until", clock - clock % TownEngine.BELL_EVERY_MS + TownEngine.BELL_LASTS_MS));
        }
        view.put("events", List.copyOf(t.events));
        return view;
    }

    private static Map<String, Object> row(Room room, Table t, Seat seat, boolean closed) {
        Player p = room.players.get(seat.id);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", seat.id);
        row.put("name", p == null ? "" : p.displayName);
        row.put("pos", seat.pos);
        row.put("cash", seat.cash);
        row.put("worth", worth(t, seat));
        row.put("debt", debt(seat));
        row.put("energy", seat.energy);
        row.put("shield", seat.shield);
        row.put("detained", seat.detained);
        row.put("detainedRounds", seat.detainedRounds);
        row.put("freeStreak", seat.freeStreak);
        row.put("wrongs", seat.wrongs);
        row.put("cards", seat.hand.size());
        row.put("rolled", seat.rolled);
        row.put("set", seat.set);
        row.put("dice", List.of(seat.dice[0], seat.dice[1]));
        row.put("nudge", seat.nudge);
        row.put("flying", seat.flying);
        row.put("choosing", t.phase.equals("DEAL") && (seat.deal != null || !seat.debts.isEmpty()));
        row.put("asked", seat.ask == null ? null : seat.ask.purpose);
        row.put("answered", seat.ask != null && seat.ask.mark != null);
        row.put("right", closed && seat.ask != null ? Boolean.TRUE.equals(seat.ask.mark) : null);
        row.put("pet", seat.pet);
        row.put("petStage", seat.petStage);
        row.put("online", online(room, seat.id));
        return row;
    }
}
