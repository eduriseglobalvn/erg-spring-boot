package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.TownTable.event;
import static com.erg.ergspringboot.lms.internal.game.TownTable.pay;
import static com.erg.ergspringboot.lms.internal.game.TownTable.rent;

import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Card;
import com.erg.ergspringboot.lms.internal.game.TownBoard.Tile;
import com.erg.ergspringboot.lms.internal.game.TownTable.Ask;
import com.erg.ergspringboot.lms.internal.game.TownTable.Plot;
import com.erg.ergspringboot.lms.internal.game.TownTable.Seat;
import com.erg.ergspringboot.lms.internal.game.TownTable.Table;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/** What the squares of the TOWN game do: to a piece that arrives, and once its player has answered. */
final class TownSquares {

    private TownSquares() {
    }

    static void salary(Table t, Seat seat) {
        int amount = TownEngine.SALARY * (t.bell.equals("GOLD") ? 2 : 1);
        seat.cash += amount;
        event(t, "salary", Map.of("by", seat.id, "amount", amount));
    }

    /** What happens on arrival, before any question. */
    static void land(Table t, Seat seat, RandomGenerator random) {
        switch (TownBoard.tile(seat.pos).kind()) {
            case EXPRESS -> seat.flying = true;
            case BOX -> card(t, seat, random);
            case DETENTION -> {
                seat.energy = TownEngine.MAX_ENERGY;
                event(t, "visit", Map.of("by", seat.id));
            }
            case RECESS -> detain(t, seat, "RECESS");
            default -> { }
        }
    }

    private static void card(Table t, Seat seat, RandomGenerator random) {
        int kept = seat.hand.size() < TownEngine.MAX_HAND ? TownBoard.HAND_CARDS.size() : 0;
        int index = random.nextInt(TownBoard.CARDS.size() + kept);
        event(t, "card", Map.of("by", seat.id, "card", index));
        if (index >= TownBoard.CARDS.size()) {
            seat.hand.add(TownBoard.HAND_CARDS.get(index - TownBoard.CARDS.size()));
            return;
        }
        Card card = TownBoard.CARDS.get(index);
        if (card.cash() > 0) seat.cash += card.cash();
        if (card.cash() < 0) pay(t, seat, null, -card.cash());
        for (Seat other : t.seats.values()) {
            if (other == seat || card.fromEach() == 0) continue;
            if (card.fromEach() > 0) pay(t, other, seat, card.fromEach());
            else pay(t, seat, other, -card.fromEach());
        }
        seat.energy = Math.min(TownEngine.MAX_ENERGY, seat.energy + card.energy());
        if (card.toGate()) {
            seat.pos = 0;
            salary(t, seat);
        }
    }

    // ---- detention -----------------------------------------------------------------------------------------

    /** Sends a player to detention, unless they hold a pardon. {@code why}: RECESS, SUMMON or WRONG. Returns whether they went. */
    static boolean detain(Table t, Seat seat, String why) {
        seat.wrongs = 0;
        if (seat.hand.remove("PARDON")) {
            event(t, "pardoned", Map.of("by", seat.id));
            return false;
        }
        seat.pos = TownBoard.DETENTION;
        seat.detained = true;
        seat.detainedRounds = 0;
        seat.freeStreak = 0;
        seat.flying = false;
        event(t, "detained", Map.of("by", seat.id, "why", why));
        return true;
    }

    /** {@code how}: ANSWERS, PAID or TIME. */
    static void free(Table t, Seat seat, String how) {
        seat.detained = false;
        event(t, "freed", Map.of("by", seat.id, "how", how));
    }

    // ---- after the answers ---------------------------------------------------------------------------------

    static String purpose(Table t, Seat seat) {
        Tile at = TownBoard.tile(seat.pos);
        return switch (at.kind()) {
            case FEE -> "FEE";
            case STAGE -> t.seats.size() > 1 ? "DUEL" : "BONUS";
            case PLOT, BUS -> {
                Plot plot = t.plots.get(seat.pos);
                yield plot == null ? "BUY" : !plot.owner.equals(seat.id) ? "RENT"
                        : plot.level < TownTable.maxLevel(t, seat.pos, seat.id) ? "UPGRADE" : "BONUS";
            }
            default -> "BONUS";
        };
    }

    /** Whether the player answered the question of their square right; one in detention has none. */
    static boolean right(Seat seat) {
        return seat.ask != null && !seat.ask.purpose.equals("JAIL") && Boolean.TRUE.equals(seat.ask.mark);
    }

    /** Settles every square of the round at once. */
    static void resolve(Room room, Table t) {
        List<Seat> asked = t.seats.values().stream().filter(s -> s.ask != null && !s.ask.purpose.equals("JAIL")).toList();
        asked.stream().filter(s -> !s.ask.with.isEmpty()).map(s -> s.ask.tile).distinct()
                .forEach(tile -> meet(t, tile, asked.stream().filter(s -> s.ask.tile == tile).toList()));
        for (Seat seat : asked) settle(room, t, seat);
        if (t.bell.equals("ORAL")) {
            List<Seat> fined = asked.stream().filter(s -> Boolean.FALSE.equals(s.ask.mark) && s.cash > 0).toList();
            fined.forEach(s -> s.cash -= Math.min(s.cash, TownEngine.ORAL_FINE));
            if (!fined.isEmpty()) event(t, "oral", Map.of("ids", fined.stream().map(s -> s.id).toList(), "amount", TownEngine.ORAL_FINE));
        }
        t.seats.values().forEach(s -> TownTable.settle(t, s));
        for (Seat seat : asked) {
            // A race for a free square leaves the choice to its winner only.
            boolean lost = seat.ask.purpose.equals("BUY") && !seat.ask.with.isEmpty() && first(t, seat.ask) != seat;
            seat.deal = lost ? null : TownDeals.offer(t, seat, seat.ask);
        }
        for (Seat seat : asked) if (seat.wrongs >= TownEngine.WRONGS_TO_DETENTION) detain(t, seat, "WRONG");
    }

    /** The fastest right answer among the players on the same square; null when all were wrong. */
    private static Seat first(Table t, Ask ask) {
        return t.seats.values().stream().filter(s -> right(s) && s.ask.tile == ask.tile && !s.ask.with.isEmpty())
                .min(Comparator.comparingLong(s -> s.ask.answeredAt)).orElse(null);
    }

    /** Players on the same square: they race for a free one, and duel on any other. */
    private static void meet(Table t, int tile, List<Seat> here) {
        Seat winner = first(t, here.getFirst().ask);
        List<String> ids = here.stream().map(s -> s.id).toList();
        if (here.getFirst().ask.purpose.equals("BUY")) {
            event(t, "race", Map.of("ids", ids, "winner", winner == null ? "" : winner.id, "tile", tile));
            if (winner == null || winner.cash < TownBoard.tile(tile).price()) t.forAuction.add(tile);
            here.stream().filter(s -> s != winner && right(s)).forEach(s -> bonus(t, s, TownEngine.BONUS));
            return;
        }
        int amount = 0;
        for (Seat loser : here) if (winner != null && loser != winner) amount += pay(t, loser, winner, TownEngine.DUEL);
        event(t, "duel", Map.of("ids", ids, "winner", winner == null ? "" : winner.id, "amount", amount));
    }

    private static void bonus(Table t, Seat seat, int amount) {
        int paid = amount * (t.bell.equals("GOLD") ? 2 : 1);
        seat.cash += paid;
        event(t, "bonus", Map.of("by", seat.id, "amount", paid));
    }

    private static void settle(Room room, Table t, Seat seat) {
        Ask ask = seat.ask;
        boolean right = right(seat);
        switch (ask.purpose) {
            case "BUY" -> {
                if (!right && ask.with.isEmpty()) event(t, "nobuy", Map.of("by", seat.id, "tile", ask.tile));
            }
            case "RENT" -> rentDue(room, t, seat, right);
            case "FEE" -> {
                if (right) event(t, "feeFree", Map.of("by", seat.id));
                else event(t, "fee", Map.of("by", seat.id, "amount", pay(t, seat, null, TownBoard.tile(ask.tile).price())));
            }
            case "DUEL" -> {
                // The rival answered the question of their own square; in detention or absent counts as wrong.
                Seat rival = t.seats.get(ask.rival);
                Seat winner = right == right(rival) ? null : right ? seat : rival;
                int amount = winner == null ? 0 : pay(t, winner == seat ? rival : seat, winner, TownEngine.DUEL);
                event(t, "duel", Map.of("ids", List.of(seat.id, rival.id), "winner", winner == null ? "" : winner.id, "amount", amount));
            }
            default -> {
                if (right) bonus(t, seat, TownEngine.BONUS);
            }
        }
    }

    private static void rentDue(Room room, Table t, Seat seat, boolean right) {
        int tile = seat.ask.tile;
        Seat owner = t.seats.get(t.plots.get(tile).owner);
        if (owner.detained) {
            event(t, "norent", Map.of("by", seat.id, "to", owner.id, "tile", tile));
            return;
        }
        if (seat.shield) {
            seat.shield = false;
            event(t, "shielded", Map.of("by", seat.id, "tile", tile));
        } else {
            // A right answer takes a little off: more for a question that is harder to answer.
            String kind = room.questions.get(seat.ask.question).kind;
            int off = !right ? 0 : "single_choice".equals(kind) || "true_false".equals(kind) ? 5 : 10;
            // Whoever collects this player's rents may themselves be the visitor: then nothing changes hands.
            Seat to = owner.collector == null ? owner : t.seats.get(owner.collector);
            int amount = rent(t, tile) * (100 - off) / 100;
            int paid = to == seat ? 0 : pay(t, seat, to, amount);
            event(t, "rent", Map.of("by", seat.id, "to", to.id, "tile", tile, "amount", paid, "off", off));
        }
        if (right(owner)) {
            owner.cash += TownEngine.OWNER_BONUS;
            event(t, "ownerBonus", Map.of("by", owner.id, "amount", TownEngine.OWNER_BONUS));
        }
    }

    /** The richest other player, whom the stage puts a player up against. */
    static String richestRival(Table t, Seat seat) {
        return t.seats.values().stream().filter(s -> s != seat).max(Comparator.comparingInt(s -> TownTable.worth(t, s))).map(s -> s.id).orElse(null);
    }
}
