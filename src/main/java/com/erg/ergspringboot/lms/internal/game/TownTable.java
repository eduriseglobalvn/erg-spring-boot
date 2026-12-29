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

/**
 * One table of the TOWN game: what is kept of it with the room, the sums read from it (rent, worth), and what its
 * members are sent. {@link TownEngine} is the only one that changes it.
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
        /** Sent to detention: the next roll moves only on a double. */
        public boolean detained;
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

    /** A choice of the player whose turn it is, on the square they stand on, after the answers. */
    public static class Deal {
        /** BUILD (buy a free square or build higher on one's own) or TAKEOVER (a rival's square). */
        public String kind;
        public int tile;
        /** BUILD: how high the square is built now, 0 when it is still free. */
        public int level;
    }

    public static class Table {
        public int no;
        public List<String> order = new ArrayList<>();
        public int turn;
        public int turnNo = 1;
        /** ROLL, ROLLED, FLY, QUESTION, RESULT, DEAL or AUCTION. */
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
        public Deal deal;
        /** A square nobody bought in this turn: it goes to auction after the result was shown. */
        public int unsold = -1;
        public List<Integer> queue = new ArrayList<>();
        public String bell = "";
        public List<Map<String, Object>> events = new ArrayList<>();
        public long eventSeq;
        public transient boolean dirty;
    }

    /** Rent per level, in halves of the base rent (a fifth of the price). */
    private static final int[] RENT_HALVES = {2, 5, 10};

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

    static int upgradeCost(Table t, int tile) {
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

    private static final int MAX_EVENTS = 16;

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
     * Moves money to another player, or to the bank when {@code to} is null. Who cannot pay sells: a level first,
     * then the square, the cheapest first, for half of what it cost. Returns what was really paid.
     */
    static int pay(Table t, Seat from, Seat to, int amount) {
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

    static boolean online(Room room, String id) {
        return room.connections.containsKey(id);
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
            row.put("detained", seat.detained);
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
        if (t.deal != null && t.phase.equals("DEAL")) {
            view.put("deal", Map.of("kind", t.deal.kind, "tile", t.deal.tile, "level", t.deal.level,
                    "step", upgradeCost(t, t.deal.tile), "cost", TownDeals.takeover(t, t.deal.tile)));
        }
        if (!t.bell.isEmpty()) {
            long clock = now - room.clockZero;
            view.put("bell", Map.of("kind", t.bell, "until", clock - clock % TownEngine.BELL_EVERY_MS + TownEngine.BELL_LASTS_MS));
        }
        view.put("events", List.copyOf(t.events));
        return view;
    }
}
