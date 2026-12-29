package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.TownTable.event;
import static com.erg.ergspringboot.lms.internal.game.TownTable.maxLevel;
import static com.erg.ergspringboot.lms.internal.game.TownTable.own;
import static com.erg.ergspringboot.lms.internal.game.TownTable.upgradeCost;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Kind;
import com.erg.ergspringboot.lms.internal.game.TownTable.Ask;
import com.erg.ergspringboot.lms.internal.game.TownTable.Deal;
import com.erg.ergspringboot.lms.internal.game.TownTable.Offer;
import com.erg.ergspringboot.lms.internal.game.TownTable.Plot;
import com.erg.ergspringboot.lms.internal.game.TownTable.Seat;
import com.erg.ergspringboot.lms.internal.game.TownTable.Table;
import java.util.List;
import java.util.Map;

/**
 * How squares change hands by choice. A right answer lets a player choose on the square they stand on: which building
 * to buy on a free square, how far to build on their own, or to take a rival's square over. Apart from that, two
 * players may trade squares and money.
 */
final class TownDeals {

    private TownDeals() {
    }

    /** The choice made for a player who lets the time run out. */
    static final int DEFAULT = -1;
    static final long OFFER_MS = 10_000;
    private static final int OFFER_SQUARES = 5;

    /** The choice a square gives after the answers, or none. */
    static Deal offer(Table t, Seat seat, Ask ask) {
        if (!Boolean.TRUE.equals(ask.mark)) return null;
        Plot plot = t.plots.get(ask.tile);
        boolean build = switch (ask.purpose) {
            case "BUY" -> seat.cash >= TownBoard.tile(ask.tile).price();
            case "UPGRADE" -> plot.level < maxLevel(t, ask.tile, seat.id) && seat.cash >= upgradeCost(t, ask.tile);
            default -> false;
        };
        boolean take = ask.purpose.equals("RENT") && TownBoard.tile(ask.tile).kind() == Kind.PLOT && seat.cash >= takeover(t, ask.tile);
        if (!build && !take) return null;
        Deal deal = new Deal();
        deal.kind = build ? "BUILD" : "TAKEOVER";
        deal.tile = ask.tile;
        deal.level = plot == null ? 0 : plot.level;
        return deal;
    }

    /** Taking a square from its owner costs twice what it is worth, and the owner gets it all. */
    static int takeover(Table t, int tile) {
        return t.plots.containsKey(tile) ? 2 * TownTable.value(t, tile) : 0;
    }

    /** What building a free or owned square up to {@code level} costs: the square itself first, then each level above the first. */
    static int cost(Table t, Deal deal, int level) {
        int square = deal.level == 0 ? TownBoard.tile(deal.tile).price() : 0;
        return square + (level - Math.max(1, deal.level)) * upgradeCost(t, deal.tile);
    }

    /** Carries the choice out. BUILD: the level to build to, the present one for nothing. TAKEOVER: 1 to take the square. */
    static void close(Table t, Seat seat, int level) {
        Deal deal = seat.deal;
        Plot plot = t.plots.get(deal.tile);
        boolean take = deal.kind.equals("TAKEOVER");
        // Meanwhile the square may have been sold, traded or taken: then there is nothing left to choose.
        boolean gone = take ? plot == null || plot.owner.equals(seat.id)
                : deal.level == 0 ? plot != null : plot == null || !plot.owner.equals(seat.id) || plot.level != deal.level;
        if (gone) {
            seat.deal = null;
            return;
        }
        if (take) {
            if (level == DEFAULT || level == 0) {
                seat.deal = null;
                return;
            }
            int cost = takeover(t, deal.tile);
            if (seat.cash < cost) throw new GameException("NO_MONEY", "Not enough money");
            Seat owner = t.seats.get(plot.owner);
            seat.cash -= cost;
            owner.cash += cost;
            TownTable.settle(t, owner);
            plot.owner = seat.id;
            seat.deal = null;
            event(t, "taken", Map.of("by", seat.id, "from", owner.id, "tile", deal.tile, "amount", cost));
            whole(t, seat, deal.tile);
            return;
        }
        // Who lets the time run out builds one step, when the money is there.
        int most = Math.max(deal.level, maxLevel(t, deal.tile, seat.id));
        int wanted = level != DEFAULT ? level : deal.level < most && seat.cash >= cost(t, deal, deal.level + 1) ? deal.level + 1 : deal.level;
        if (wanted < deal.level || wanted > most) throw new GameException("BAD_UPGRADE", "No such building here");
        int cost = cost(t, deal, wanted);
        if (wanted > deal.level && seat.cash < cost) throw new GameException("NO_MONEY", "Not enough money");
        seat.deal = null;
        if (wanted == deal.level) return;
        seat.cash -= cost;
        if (deal.level == 0) own(t, deal.tile, seat);
        t.plots.get(deal.tile).level = wanted;
        event(t, deal.level == 0 ? "bought" : "upgraded", Map.of("by", seat.id, "tile", deal.tile, "price", cost, "level", wanted));
        if (deal.level == 0) whole(t, seat, deal.tile);
    }

    /** Tells the table when this square completed its group. */
    static void whole(Table t, Seat seat, int tile) {
        if (TownTable.whole(t, tile, seat.id)) event(t, "group", Map.of("by", seat.id, "group", TownBoard.tile(tile).group()));
    }

    // ---- trades --------------------------------------------------------------------------------------------

    static void propose(Table t, Seat from, String to, List<Integer> give, List<Integer> want, int cash, long clock) {
        Seat other = t.seats.get(to);
        if (from.offered || t.phase.equals("WALK") || t.phase.equals("QUESTION")) throw new GameException("NO_OFFER", "No offer possible now");
        if (other == null || other == from || give.size() + want.size() == 0 || give.size() > OFFER_SQUARES || want.size() > OFFER_SQUARES) {
            throw new GameException("BAD_OFFER", "No such offer");
        }
        Offer offer = new Offer();
        offer.from = from.id;
        offer.to = to;
        offer.give = List.copyOf(give);
        offer.want = List.copyOf(want);
        offer.cash = cash;
        if (!possible(t, offer)) throw new GameException("BAD_OFFER", "No such offer");
        from.offered = true;
        // Its number comes from the events, which only ever count up.
        event(t, "offered", Map.of("by", from.id, "to", to));
        offer.id = t.eventSeq;
        offer.until = clock + OFFER_MS;
        t.offers.add(offer);
    }

    static void reply(Table t, Seat seat, long id, boolean yes, long clock) {
        Offer offer = t.offers.stream().filter(o -> o.id == id && o.to.equals(seat.id) && clock < o.until).findFirst()
                .orElseThrow(() -> new GameException("NO_OFFER", "The offer is gone"));
        t.offers.remove(offer);
        Seat from = t.seats.get(offer.from);
        if (!yes || !possible(t, offer)) {
            event(t, "refused", Map.of("by", seat.id, "to", from.id));
            if (yes) throw new GameException("BAD_OFFER", "The offer is no longer possible");
            return;
        }
        from.cash -= offer.cash;
        seat.cash += offer.cash;
        offer.give.forEach(tile -> t.plots.get(tile).owner = seat.id);
        offer.want.forEach(tile -> t.plots.get(tile).owner = from.id);
        event(t, "traded", Map.of("by", from.id, "to", seat.id, "give", offer.give, "want", offer.want, "amount", offer.cash));
        offer.give.stream().map(tile -> TownBoard.tile(tile).group()).distinct().forEach(group -> wholeGroup(t, seat, group, offer.give));
        offer.want.stream().map(tile -> TownBoard.tile(tile).group()).distinct().forEach(group -> wholeGroup(t, from, group, offer.want));
    }

    private static void wholeGroup(Table t, Seat seat, int group, List<Integer> tiles) {
        tiles.stream().filter(tile -> TownBoard.tile(tile).group() == group).findFirst().ifPresent(tile -> whole(t, seat, tile));
    }

    /** Both still own what they give and can pay it; nobody trades while in debt. */
    private static boolean possible(Table t, Offer offer) {
        Seat from = t.seats.get(offer.from);
        Seat to = t.seats.get(offer.to);
        return owns(t, from, offer.give) && owns(t, to, offer.want) && from.debts.isEmpty() && to.debts.isEmpty()
                && offer.cash <= from.cash && -(long) offer.cash <= to.cash;
    }

    private static boolean owns(Table t, Seat seat, List<Integer> tiles) {
        return tiles.stream().distinct().count() == tiles.size()
                && tiles.stream().allMatch(tile -> t.plots.containsKey(tile) && t.plots.get(tile).owner.equals(seat.id));
    }
}
