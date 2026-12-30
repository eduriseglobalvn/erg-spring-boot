package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * A machine player of a trial match ({@link GamePractice}). It only decides what to say: the message then goes the way
 * of every player's message, so no rule of a game is repeated or bent here. It is meant to be beaten: it takes its time,
 * and answers three questions in ten wrong. Reads the room; the caller holds its lock.
 */
final class PracticeBot {

    /** A message as a client would send it. */
    record Say(String type, Map<String, Object> data) { }

    /** What the bot wants to do next. {@code key} names the situation: a new one starts a new wait. */
    private record Wish(String key, int think, int spread, Supplier<Say> say) { }

    private static final double RIGHT = 0.7;
    private static final List<String> PETS = List.of("meo", "shiba", "tho");
    private static final int PET_STAGE = 2;
    private static final Map<String, Object> NOTHING = Map.of();

    private final Conn conn;
    private final int no;
    private final RandomGenerator random;
    private final PracticePopMoves pop;
    private boolean dressed;
    private String key = "";
    private long due;
    /** The last station of Đại Chiến Bóng Nước this bot asked its questions at. */
    private long station = -1;

    PracticeBot(Conn conn, int no, RandomGenerator random) {
        this.conn = conn;
        this.no = no;
        this.random = random;
        this.pop = new PracticePopMoves(random);
    }

    Conn conn() {
        return conn;
    }

    /** What the bot says now; null while it has nothing to say or is still thinking. */
    Say next(Room room, long now) {
        Player me = room.players.get(conn.userId());
        if (room.status != Status.RUNNING || me == null) return null;
        long clock = now - room.clockZero;
        Say look = dressed ? null : dress(room, me);
        if (look != null) return look;
        PopEngine.Table maze = room.pop.get(me.team);
        PopEngine.Pawn pawn = maze == null ? null : maze.pawns.get(me.userId);
        if (pawn != null && PopEngine.playing(clock) && pawn.up()) return pop.next(maze, pawn, clock);
        Wish wish = wish(room, me, clock);
        if (wish == null) {
            key = "";
            return null;
        }
        if (!wish.key.equals(key)) {
            key = wish.key;
            due = now + wish.think + random.nextInt(wish.spread);
        }
        if (now < due) return null;
        key = "";
        return wish.say.get();
    }

    /** The PET the others see, said once the bot has a place in the game. */
    private Say dress(Room room, Player me) {
        String species = PETS.get(no % PETS.size());
        String look = species + ":" + PET_STAGE;
        TownTable.Table town = room.town.get(me.team);
        SeaEngine.Table sea = room.sea.get(me.team);
        PopEngine.Table maze = room.pop.get(me.team);
        Say say = town != null && town.seats.containsKey(me.userId) ? new Say("town.pet", Map.of("species", species, "stage", PET_STAGE))
                : sea != null && sea.seats.containsKey(me.userId) ? new Say("sea.pet", Map.of("look", look))
                : maze != null && maze.pawns.containsKey(me.userId) ? new Say("pop.pet", Map.of("look", look)) : null;
        dressed = say != null;
        return say;
    }

    private Wish wish(Room room, Player me, long clock) {
        Wish asked = asked(room, me);
        if (asked != null) return asked;
        if (room.town.containsKey(me.team)) return town(room, room.town.get(me.team), me, clock);
        if (room.sea.containsKey(me.team)) return sea(room.sea.get(me.team), me);
        // The station between two mazes: a set of questions for more power, once a round.
        long round = clock / PopEngine.ROUND_MS;
        boolean open = PopEngine.TYPE.equals(room.gameType) && !PopEngine.playing(clock) && clock % PopEngine.ROUND_MS < PopEngine.STATION_MS / 2;
        return open && round != station ? new Wish("station" + round, 500, 1500, () -> {
            station = round;
            return round("STATION");
        }) : null;
    }

    // ---- questions and boxes, the same in every game that has them -------------------------------------------

    private Wish asked(Room room, Player me) {
        String at = me.screen + "" + me.answered;
        return switch (me.screen) {
            case QUESTION -> new Wish(at, 3000, 4500, () -> {
                Question q = room.questions.get(me.current);
                return new Say("answer", Map.of("questionId", q.id, "answer", answer(q)));
            });
            case EXPLAIN, LOOT_RESULT -> new Wish(at, 1500, 1000, () -> new Say("next", NOTHING));
            case LOOT_PICK -> new Wish(at, 1200, 1500, () -> new Say("loot.pick", Map.of("slot", random.nextInt(me.slots.size()))));
            case HACK_TARGET -> new Wish(at, 1500, 1500, () -> new Say("hack.aim", Map.of("playerId", any(me.hackChoices))));
            case HACK_GUESS -> new Wish(at, 2500, 2500, () -> new Say("hack.guess", Map.of("option", random.nextInt(me.guessOptions.size()))));
            default -> null;
        };
    }

    /** An answer as the player sends it; of the kinds in {@code practice-questions.json}. Empty is wrong. */
    private Map<String, Object> answer(Question q) {
        if (random.nextDouble() >= RIGHT) return NOTHING;
        return switch (q.kind) {
            case "single_choice", "true_false" -> Map.of("choiceId", q.answerKey.get("correctChoiceId"));
            case "multiple_response" -> Map.of("choiceIds", q.answerKey.get("correctChoiceIds"));
            case "numeric" -> Map.of("value", q.answerKey.get("value"));
            default -> NOTHING;
        };
    }

    private static Say round(String kind) {
        return new Say("round.request", Map.of("kind", kind));
    }

    private <T> T any(List<T> list) {
        return list.get(random.nextInt(list.size()));
    }

    // ---- Phố Tri Thức ---------------------------------------------------------------------------------------

    private Wish town(Room room, TownTable.Table t, Player me, long clock) {
        String at = t.phase + t.round;
        TownTable.Seat seat = t.seats.get(me.userId);
        if (seat == null) return null;
        TownTable.Offer offer = t.offers.stream().filter(o -> o.to.equals(seat.id)).findFirst().orElse(null);
        if (offer != null) return new Wish("offer" + offer.id, 2500, 2000, () -> new Say("town.reply", Map.of("id", offer.id, "yes", worthIt(t, offer))));
        TownTable.Ask ask = seat.ask;
        if (ask != null && ask.mark == null && clock >= ask.startsAt && (t.phase.equals("QUESTION") || ask.purpose.equals("JAIL"))) {
            return new Wish("ask" + t.round + ":" + ask.no, 3000, 5000,
                    () -> new Say("town.answer", Map.of("answer", answer(room.questions.get(ask.question)))));
        }
        return switch (t.phase) {
            case "ROLL" -> roll(t, seat, at);
            case "ROLLED" -> seat.set || !seat.rolled ? null : new Wish(at, 800, 800, () -> new Say("town.go", Map.of("nudge", 0)));
            case "WALK" -> !seat.flying ? null : new Wish(at, 2500, 1500, () -> new Say("town.fly", Map.of("tile", freePlot(t))));
            case "DEAL" -> deal(t, seat, at);
            case "AUCTION" -> bid(t, t.auction, seat);
            default -> null;
        };
    }

    private Wish roll(TownTable.Table t, TownTable.Seat seat, String at) {
        if (seat.detained) {
            return seat.detainedRounds < 2 || seat.cash < 2 * TownTable.bail(t, seat) ? null
                    : new Wish("bail" + at, 1000, 800, () -> new Say("town.bail", NOTHING));
        }
        if (seat.rolled) return seat.set ? null : new Wish("go" + at, 600, 600, () -> new Say("town.go", Map.of("nudge", 0)));
        String target = seat.played ? null : TownSquares.richestRival(t, seat);
        String card = seat.hand.stream().filter(c -> c.equals("SUMMON") || c.equals("COLLECT")).findFirst().orElse(null);
        if (card != null && target != null && !t.seats.get(target).detained) {
            return new Wish("card" + at, 900, 600, () -> new Say("town.card", Map.of("card", card, "to", target)));
        }
        return new Wish(at, 1000, 1500, () -> new Say("town.roll", NOTHING));
    }

    private Wish deal(TownTable.Table t, TownTable.Seat seat, String at) {
        if (!seat.debts.isEmpty()) {
            return t.plots.entrySet().stream().filter(e -> e.getValue().owner.equals(seat.id)).map(Map.Entry::getKey)
                    .min(Comparator.comparingInt(tile -> TownBoard.tile(tile).price()))
                    .map(tile -> new Wish("sell" + at + ":" + TownTable.debt(seat), 1200, 800, () -> new Say("town.sell", Map.of("tile", tile)))).orElse(null);
        }
        if (seat.deal == null) return null;
        return new Wish(at, 1500, 1500, () -> new Say("town.deal",
                Map.of("level", seat.deal.kind.equals("BUILD") ? seat.deal.level + 1 : random.nextInt(4) == 0 ? 1 : 0)));
    }

    /** Takes an offer that brings a fifth more than it costs. */
    private static boolean worthIt(TownTable.Table t, TownTable.Offer offer) {
        int gets = offer.give.stream().mapToInt(tile -> TownBoard.tile(tile).price()).sum() + offer.cash;
        int gives = offer.want.stream().mapToInt(tile -> TownBoard.tile(tile).price()).sum();
        return gets * 5 >= gives * 6;
    }

    /** Bids up to the price of the square, never the last money. */
    private Wish bid(TownTable.Table t, TownTable.Auction a, TownTable.Seat seat) {
        int amount = a.bidder == null ? a.bid : a.bid + TownEngine.MIN_RAISE;
        if (seat.id.equals(a.bidder) || amount > TownBoard.tile(a.tile).price() * (8 + no) / 10 || amount > seat.cash - TownEngine.SALARY) return null;
        return new Wish("bid" + t.round + ":" + a.bid, 1500, 2500, () -> new Say("town.bid", Map.of("amount", amount)));
    }

    private int freePlot(TownTable.Table t) {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < TownBoard.SIZE; i++) {
            if (TownBoard.tile(i).kind() == TownBoard.Kind.PLOT && !t.plots.containsKey(i)) free.add(i);
        }
        return free.isEmpty() ? 0 : any(free);
    }

    // ---- Hải Chiến Tri Thức ---------------------------------------------------------------------------------

    private Wish sea(SeaEngine.Table t, Player me) {
        SeaEngine.Seat seat = t.seats.get(me.userId);
        if (seat == null) return null;
        return switch (t.phase) {
            // The server has already put the ships somewhere: they are fine there.
            case "PLACE" -> seat.ready ? null : new Wish("place" + t.level, 4000, 4000, () -> new Say("sea.place", Map.of("ready", true,
                    "ships", seat.fleet.ships.stream().map(ship -> Map.of("cell", ship.cells[0], "across", ship.cells[1] == ship.cells[0] + 1)).toList())));
            case "ASK" -> seat.right != null || me.screen != Screen.PLAYING ? null : new Wish("ask" + t.turn, 300, 500, () -> round("SHOT"));
            case "FIRE" -> seat.shells <= 0 ? null : new Wish("fire" + t.turn + ":" + t.shots.size(), 1500, 1500, () -> fire(t, seat));
            default -> null;
        };
    }

    private Say fire(SeaEngine.Table t, SeaEngine.Seat seat) {
        List<SeaEngine.Seat> rivals = t.seats.values().stream().filter(one -> one != seat && !one.fleet.down()).toList();
        if (rivals.isEmpty()) return null;
        SeaEngine.Seat rival = any(rivals);
        return new Say("sea.fire", Map.of("target", rival.id, "cell", aim(rival.fleet, t.side), "big", false));
    }

    /** Beside a ship that was hit and still floats, otherwise anywhere: nothing a player could not see. */
    private int aim(SeaEngine.Fleet fleet, int side) {
        List<Integer> free = new ArrayList<>();
        List<Integer> near = new ArrayList<>();
        for (int cell = 0; cell < fleet.shot.length; cell++) {
            if (fleet.shot[cell] != 0) continue;
            free.add(cell);
            if (cell % side > 0 && burning(fleet, cell - 1) || cell % side < side - 1 && burning(fleet, cell + 1)
                    || burning(fleet, cell - side) || burning(fleet, cell + side)) near.add(cell);
        }
        return any(near.isEmpty() ? free : near);
    }

    private static boolean burning(SeaEngine.Fleet fleet, int cell) {
        if (cell < 0 || cell >= fleet.shot.length || fleet.shot[cell] != SeaEngine.HIT) return false;
        for (SeaEngine.Ship ship : fleet.ships) {
            for (int one : ship.cells) if (one == cell) return !ship.sunk();
        }
        return false;
    }
}
