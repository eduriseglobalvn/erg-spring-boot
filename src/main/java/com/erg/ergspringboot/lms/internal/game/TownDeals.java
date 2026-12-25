package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.TownTable.event;
import static com.erg.ergspringboot.lms.internal.game.TownTable.own;
import static com.erg.ergspringboot.lms.internal.game.TownTable.upgradeCost;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Kind;
import com.erg.ergspringboot.lms.internal.game.TownTable.Ask;
import com.erg.ergspringboot.lms.internal.game.TownTable.Deal;
import com.erg.ergspringboot.lms.internal.game.TownTable.Plot;
import com.erg.ergspringboot.lms.internal.game.TownTable.Seat;
import com.erg.ergspringboot.lms.internal.game.TownTable.Table;
import java.util.Map;

/**
 * What a right answer lets the player whose turn it is choose on the square they stand on: which building to buy on
 * a free square, how far to build on their own, or to take a rival's square over. Building happens only here, so a
 * square grows when its owner comes by.
 */
final class TownDeals {

    private TownDeals() {
    }

    static final long DEAL_MS = 12_000;
    /** The choice made for a player who lets the time run out. */
    static final int DEFAULT = -1;

    /** The choice a square gives after the answers, or none. */
    static Deal offer(Table t, Seat seat, Ask ask, boolean right) {
        Plot plot = t.plots.get(ask.tile);
        boolean build = switch (ask.purpose) {
            case "BUY" -> right && seat.cash >= TownBoard.tile(ask.tile).price();
            case "UPGRADE" -> right && plot.level < TownEngine.MAX_LEVEL && seat.cash >= upgradeCost(t, ask.tile);
            default -> false;
        };
        boolean take = ask.purpose.equals("RENT") && right && TownBoard.tile(ask.tile).kind() == Kind.PLOT && seat.cash >= takeover(t, ask.tile);
        if (!build && !take) return null;
        Deal deal = new Deal();
        deal.kind = build ? "BUILD" : "TAKEOVER";
        deal.tile = ask.tile;
        deal.level = plot == null ? 0 : plot.level;
        return deal;
    }

    /** Taking a square from its owner costs twice what it is worth, and the owner gets it all. */
    static int takeover(Table t, int tile) {
        Plot plot = t.plots.get(tile);
        int price = TownBoard.tile(tile).price();
        return plot == null ? 0 : 2 * (price + (plot.level - 1) * price / 2);
    }

    /** What building a free or owned square up to {@code level} costs: the square itself first, then each level above the first. */
    static int cost(Table t, Deal deal, int level) {
        int square = deal.level == 0 ? TownBoard.tile(deal.tile).price() : 0;
        return square + (level - Math.max(1, deal.level)) * upgradeCost(t, deal.tile);
    }

    /** Carries the choice out. BUILD: the level to build to, the present one for nothing. TAKEOVER: 1 to take the square. */
    static void close(Table t, Seat seat, int level) {
        Deal deal = t.deal;
        if (deal.kind.equals("TAKEOVER")) {
            if (level == DEFAULT || level == 0) return;
            int cost = takeover(t, deal.tile);
            if (seat.cash < cost) throw new GameException("NO_MONEY", "Not enough money");
            Plot plot = t.plots.get(deal.tile);
            Seat owner = t.seats.get(plot.owner);
            seat.cash -= cost;
            owner.cash += cost;
            plot.owner = seat.id;
            event(t, "taken", Map.of("by", seat.id, "from", owner.id, "tile", deal.tile, "amount", cost));
            return;
        }
        // Who lets the time run out builds one step, when the money is there.
        int wanted = level != DEFAULT ? level : seat.cash >= cost(t, deal, deal.level + 1) ? deal.level + 1 : deal.level;
        if (wanted < deal.level || wanted > TownEngine.MAX_LEVEL) throw new GameException("BAD_UPGRADE", "No such building here");
        int cost = cost(t, deal, wanted);
        if (wanted > deal.level && seat.cash < cost) throw new GameException("NO_MONEY", "Not enough money");
        if (wanted == deal.level) {
            if (deal.level > 0) return;
            t.unsold = deal.tile;
            event(t, "nobuy", Map.of("by", seat.id, "tile", deal.tile));
            return;
        }
        seat.cash -= cost;
        if (deal.level == 0) own(t, deal.tile, seat);
        t.plots.get(deal.tile).level = wanted;
        event(t, deal.level == 0 ? "bought" : "upgraded", Map.of("by", seat.id, "tile", deal.tile, "price", cost, "level", wanted));
    }
}
