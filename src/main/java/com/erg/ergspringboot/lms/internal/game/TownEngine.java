package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.TownTable.event;
import static com.erg.ergspringboot.lms.internal.game.TownTable.online;
import static com.erg.ergspringboot.lms.internal.game.TownTable.own;
import static com.erg.ergspringboot.lms.internal.game.TownTable.worth;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameEngine.Grader;
import com.erg.ergspringboot.lms.internal.game.GameModel.AnswerRecord;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import com.erg.ergspringboot.lms.internal.game.TownTable.Ask;
import com.erg.ergspringboot.lms.internal.game.TownTable.Auction;
import com.erg.ergspringboot.lms.internal.game.TownTable.Seat;
import com.erg.ergspringboot.lms.internal.game.TownTable.Table;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Rules of the TOWN game (Phố Tri Thức): the players of a group sit at one table and play in rounds, all at the same
 * time. A round is a throw, a walk, one question for each player about the square they came to, the result, and the
 * choices it gave. Players who meet on a square get the same question, and the fastest right answer wins there. The
 * server decides everything; clients only show a table and send what their player chose.
 *
 * <p>No I/O. Times inside a table are on the game clock ({@code now - room.clockZero}), which stands still while
 * the room is paused, so no deadline needs moving. The caller holds the room lock.
 */
public final class TownEngine {

    static final int START_CASH = 1500;
    static final int SALARY = 200;
    static final int BONUS = 50;
    static final int DUEL = 100;
    static final int OWNER_BONUS = 30;
    static final int ORAL_FINE = 30;
    static final int MAX_ENERGY = 3;
    static final int SHIELD_COST = 2;
    static final int MAX_LEVEL = 3;
    static final int MIN_RAISE = 10;
    static final int MAX_HAND = 2;
    /** So many wrong answers in a row send a player to detention: guessing at random does not pay. */
    static final int WRONGS_TO_DETENTION = 6;
    /** Right answers in a row that open detention, and the questions a detained player gets in a round. */
    static final int FREE_STREAK = 3;
    static final int BAIL_PERCENT = 20;
    /** Nobody stays longer than this many rounds. */
    static final int DETENTION_ROUNDS = 5;
    static final long ROLL_MS = 5_000;
    static final long ROLLED_MS = 4_000;
    static final long WALK_MS = 3_000;
    static final long FLY_MS = 6_000;
    static final long ANSWER_MS = 15_000;
    static final long RESULT_MS = 4_000;
    static final long DEAL_MS = 5_000;
    /** Choosing what to sell takes longer than choosing what to build. */
    static final long DEBT_MS = 10_000;
    static final long AUCTION_MS = 8_000;
    static final long BID_EXTENDS_MS = 3_000;
    /** However the bids go, an auction is over after this long. */
    static final long AUCTION_MAX_MS = 16_000;
    static final long BELL_EVERY_MS = 180_000;
    static final long BELL_LASTS_MS = 50_000;
    /** The last part of a game, when every rent is doubled. */
    static final long RUSH_MS = 180_000;
    /** GOLD: salary and bonus doubled. MARKET: upgrades at half price. ORAL: a wrong answer costs a fine. */
    static final List<String> BELLS = List.of("GOLD", "MARKET", "ORAL");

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
        boolean rush = room.endsAt > 0 && room.endsAt - now <= RUSH_MS;
        for (Table table : room.town.values()) {
            if (!bell.equals(table.bell)) {
                table.bell = bell;
                if (!bell.isEmpty()) event(table, "bell", Map.of("kind", bell));
                touch(room, table);
            }
            if (rush != table.rush) {
                table.rush = rush;
                if (rush) event(table, "rush", Map.of());
                touch(room, table);
            }
            if (table.offers.removeIf(offer -> clock >= offer.until)) touch(room, table);
            if (clock >= table.deadline) {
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
            case "ROLL" -> closeRoll(room, t, clock);
            case "ROLLED" -> walk(t, clock);
            case "WALK" -> ask(room, t, clock);
            case "QUESTION" -> resolve(room, t, clock);
            case "RESULT" -> afterResult(room, t, clock);
            case "DEAL" -> closeDeals(t, clock);
            case "AUCTION" -> closeAuction(t, clock);
            default -> nextRound(t, clock);
        }
    }

    // ---- what a player sends -------------------------------------------------------------------------------

    public void roll(Room room, Player player, long now) {
        Table t = during(room, player, "ROLL");
        Seat seat = t.seats.get(player.userId);
        if (seat.detained || seat.rolled) throw new GameException("NOT_YOUR_TURN", "No throw now");
        roll(t, seat);
        rolled(room, t, now - room.clockZero);
    }

    /** Energy buys one more throw of the dice. */
    public void reroll(Room room, Player player, long now) {
        Table t = during(room, player, "ROLL", "ROLLED");
        Seat seat = t.seats.get(player.userId);
        if (!seat.rolled || seat.set) throw new GameException("NOT_YOUR_TURN", "No throw to change");
        if (seat.rerolled || seat.energy < 1) throw new GameException("NO_ENERGY", "No second throw left");
        seat.energy--;
        seat.rerolled = true;
        roll(t, seat);
        rolled(room, t, now - room.clockZero);
    }

    /** Lets the throw stand; energy moves the piece up to three squares further or less. */
    public void go(Room room, Player player, int nudge, long now) {
        Table t = during(room, player, "ROLL", "ROLLED");
        Seat seat = t.seats.get(player.userId);
        if (!seat.rolled || seat.set) throw new GameException("NOT_YOUR_TURN", "No throw to change");
        if (nudge < -3 || nudge > 3) throw new GameException("BAD_MOVE", "Three squares at most");
        if (nudge != 0) {
            if (seat.energy < 1) throw new GameException("NO_ENERGY", "Not enough energy");
            seat.energy--;
        }
        seat.nudge = nudge;
        seat.set = true;
        rolled(room, t, now - room.clockZero);
    }

    /** Before walking: energy for a shield that pays the next rent. */
    public void shield(Room room, Player player) {
        Table t = during(room, player, "ROLL", "ROLLED");
        Seat seat = t.seats.get(player.userId);
        if (seat.shield || seat.energy < SHIELD_COST) throw new GameException("NO_ENERGY", "Not enough energy");
        seat.energy -= SHIELD_COST;
        seat.shield = true;
        touch(room, t);
    }

    /** Plays a card from the hand, before the own throw: one a round, and none in detention. A pardon plays itself. */
    public void card(Room room, Player player, String card, String target, long now) {
        Table t = during(room, player, "ROLL");
        Seat seat = t.seats.get(player.userId);
        Seat other = t.seats.get(target);
        if (seat.detained || seat.rolled || seat.played || !seat.hand.contains(card) || card.equals("PARDON")) {
            throw new GameException("NO_CARD", "This card cannot be played now");
        }
        if (other == null || other == seat || other.detained) throw new GameException("BAD_TARGET", "Not against this player");
        seat.hand.remove(card);
        seat.played = true;
        event(t, "played", Map.of("by", seat.id, "to", other.id, "card", card));
        switch (card) {
            case "SUMMON" -> TownSquares.detain(t, other, "SUMMON");
            case "COLLECT" -> other.collector = seat.id;
            default -> {
                int pos = seat.pos;
                seat.pos = other.pos;
                other.pos = pos;
            }
        }
        rolled(room, t, now - room.clockZero);
    }

    /** Out of detention for a part of everything the player has, and into this round's throw. */
    public void bail(Room room, Player player) {
        Table t = during(room, player, "ROLL");
        Seat seat = t.seats.get(player.userId);
        int bail = TownTable.bail(t, seat);
        if (!seat.detained) throw new GameException("NOT_YOUR_TURN", "Not in detention");
        if (seat.cash < bail) throw new GameException("NO_MONEY", "Not enough money");
        seat.cash -= bail;
        event(t, "bail", Map.of("by", seat.id, "amount", bail));
        TownSquares.free(t, seat, "PAID");
        // Who paid in the last moment still gets to throw: this is decided when the time is up.
        touch(room, t);
    }

    /** From the express bus: to any other square, which then counts as landed on. */
    public void fly(Room room, Player player, int tile, long now) {
        Table t = during(room, player, "WALK");
        Seat seat = t.seats.get(player.userId);
        if (!seat.flying) throw new GameException("NOT_YOUR_TURN", "Not on the bus");
        if (tile < 0 || tile >= TownBoard.SIZE || tile == TownBoard.EXPRESS) throw new GameException("BAD_MOVE", "No such square");
        long clock = now - room.clockZero;
        seat.flying = false;
        seat.pos = tile;
        event(t, "flew", Map.of("by", seat.id, "to", tile));
        TownSquares.land(t, seat, random);
        if (seat.detained) jailAsk(room, t, seat, 1, clock);
        if (t.seats.values().stream().noneMatch(s -> s.flying)) t.deadline = Math.min(t.deadline, clock + 900);
        touch(room, t);
    }

    /** Grades the answer to the player's question; returns what the player is told about it. */
    public Map<String, Object> answer(Room room, Player player, Object raw, long now) {
        Table t = table(room, player);
        long clock = now - room.clockZero;
        Seat seat = t.seats.get(player.userId);
        Ask ask = seat.ask;
        boolean open = t.phase.equals("QUESTION") || t.phase.equals("WALK") && ask != null && ask.purpose.equals("JAIL");
        if (room.status != Status.RUNNING || !open || ask == null || ask.mark != null) {
            throw new GameException("NOT_CURRENT_QUESTION", "No question to answer now");
        }
        Question q = room.questions.get(ask.question);
        boolean correct = Boolean.TRUE.equals(grader.grade(q.kind, raw, q.answerKey, q.points).correct());
        record(room, player, ask.question, q, correct, clock - ask.startsAt);
        ask.mark = correct;
        ask.answeredAt = clock;
        if (ask.purpose.equals("JAIL")) {
            seat.freeStreak = correct ? seat.freeStreak + 1 : 0;
            if (seat.freeStreak >= FREE_STREAK) TownSquares.free(t, seat, "ANSWERS");
            else if (ask.no < FREE_STREAK) jailAsk(room, t, seat, ask.no + 1, clock);
        } else {
            if (correct) seat.energy = Math.min(MAX_ENERGY, seat.energy + 1);
            seat.wrongs = correct ? 0 : seat.wrongs + 1;
        }
        // Nobody waits for a chair that is empty.
        boolean all = t.seats.values().stream().allMatch(s -> s.ask == null || s.ask.mark != null || !online(room, s.id));
        if (all && t.phase.equals("QUESTION")) resolve(room, t, clock);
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

    /** The player's choice on the square they stand on: what to build (0 for nothing), or 1 to take a rival's square over. */
    public void deal(Room room, Player player, int level, long now) {
        Table t = during(room, player, "DEAL");
        Seat seat = t.seats.get(player.userId);
        if (seat.deal == null) throw new GameException("NOT_YOUR_TURN", "Nothing to choose");
        TownDeals.close(t, seat, level);
        dealt(room, t, now - room.clockZero);
    }

    /** A player in debt sells a level of one of their squares, or the square. */
    public void sell(Room room, Player player, int tile, long now) {
        Table t = during(room, player, "RESULT", "DEAL");
        Seat seat = t.seats.get(player.userId);
        TownTable.Plot plot = t.plots.get(tile);
        if (seat.debts.isEmpty() || plot == null || !plot.owner.equals(seat.id)) throw new GameException("BAD_SALE", "Nothing to sell here");
        TownTable.sell(t, seat, tile);
        dealt(room, t, now - room.clockZero);
    }

    public void offer(Room room, Player player, String to, List<Integer> give, List<Integer> want, int cash, long now) {
        Table t = table(room, player);
        if (room.status != Status.RUNNING) throw new GameException("NO_OFFER", "No offer possible now");
        TownDeals.propose(t, t.seats.get(player.userId), to, give, want, cash, now - room.clockZero);
        touch(room, t);
    }

    public void reply(Room room, Player player, long offer, boolean yes, long now) {
        Table t = table(room, player);
        if (room.status != Status.RUNNING) throw new GameException("NO_OFFER", "The offer is gone");
        touch(room, t);
        TownDeals.reply(t, t.seats.get(player.userId), offer, yes, now - room.clockZero);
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

    // ---- a round -------------------------------------------------------------------------------------------

    private void roll(Table t, Seat seat) {
        seat.dice = new int[] {1 + random.nextInt(6), 1 + random.nextInt(6)};
        seat.rolled = true;
        // Only a player who can spend energy has something left to decide.
        seat.set = seat.energy < 1;
        event(t, "rolled", Map.of("by", seat.id, "dice", List.of(seat.dice[0], seat.dice[1])));
    }

    /** Somebody threw, chose or was sent away: the table goes on as soon as it waits for nobody. */
    private void rolled(Room room, Table t, long clock) {
        boolean waiting = t.seats.values().stream().filter(s -> online(room, s.id))
                .anyMatch(s -> s.detained ? t.phase.equals("ROLL") && s.cash >= TownTable.bail(t, s) : !s.rolled);
        if (!waiting) closeRoll(room, t, clock);
        touch(room, t);
    }

    /** Throws for who did not, then leaves a moment to who may still change their throw. */
    private void closeRoll(Room room, Table t, long clock) {
        for (Seat seat : t.seats.values()) if (!seat.detained && !seat.rolled) roll(t, seat);
        boolean thinking = t.seats.values().stream().anyMatch(s -> !s.detained && !s.set && online(room, s.id));
        if (!thinking) {
            walk(t, clock);
        } else if (!t.phase.equals("ROLLED")) {
            t.phase = "ROLLED";
            t.deadline = clock + ROLLED_MS;
        }
    }

    /** Everybody walks at once. */
    private void walk(Table t, long clock) {
        t.phase = "WALK";
        t.deadline = clock + WALK_MS;
        for (Seat seat : t.seats.values()) {
            if (seat.detained) continue;
            seat.set = true;
            int steps = Math.max(1, seat.dice[0] + seat.dice[1] + seat.nudge);
            int from = seat.pos;
            seat.pos = (from + steps) % TownBoard.SIZE;
            event(t, "moved", Map.of("by", seat.id, "from", from, "to", seat.pos));
            if (from + steps >= TownBoard.SIZE) TownSquares.salary(t, seat);
            TownSquares.land(t, seat, random);
            if (seat.flying) t.deadline = clock + WALK_MS + FLY_MS;
        }
    }

    /** One question each; players on the same square get the same one. */
    private void ask(Room room, Table t, long clock) {
        t.phase = "QUESTION";
        t.deadline = clock + ANSWER_MS;
        Map<Integer, Integer> asked = new LinkedHashMap<>();
        for (Seat seat : t.seats.values()) {
            seat.flying = false;
            if (seat.detained) {
                if (seat.ask == null) jailAsk(room, t, seat, 1, clock);
                seat.ask.deadline = t.deadline;
                continue;
            }
            // Let out by three right answers while the others walked.
            if (seat.ask != null) continue;
            int question = asked.computeIfAbsent(seat.pos, tile -> draw(room, t));
            Ask ask = newAsk(question, TownSquares.purpose(t, seat), seat.pos, clock);
            ask.deadline = t.deadline;
            t.seats.values().stream().filter(s -> s != seat && !s.detained && s.pos == seat.pos && !free(s)).forEach(s -> ask.with.add(s.id));
            // Who meets somebody on the stage duels with them.
            if (ask.purpose.equals("DUEL")) {
                if (ask.with.isEmpty()) ask.rival = TownSquares.richestRival(t, seat);
                else ask.purpose = "BONUS";
            }
            seat.ask = ask;
        }
    }

    /** Whether the player answered their way out of detention in this very round, and so stands on no square of it. */
    private static boolean free(Seat seat) {
        return seat.ask != null && seat.ask.purpose.equals("JAIL");
    }

    private void jailAsk(Room room, Table t, Seat seat, int no, long clock) {
        Ask ask = newAsk(draw(room, t), "JAIL", TownBoard.DETENTION, clock);
        ask.no = no;
        ask.deadline = t.phase.equals("QUESTION") ? t.deadline : t.deadline + ANSWER_MS;
        seat.ask = ask;
    }

    private static Ask newAsk(int question, String purpose, int tile, long clock) {
        Ask ask = new Ask();
        ask.question = question;
        ask.purpose = purpose;
        ask.tile = tile;
        ask.startsAt = clock;
        return ask;
    }

    private int draw(Room room, Table t) {
        if (t.queue.isEmpty()) {
            for (int i = 0; i < room.questions.size(); i++) t.queue.add(i);
            Collections.shuffle(t.queue, random);
        }
        return t.queue.removeFirst();
    }

    /** Everybody answered or the time is up. */
    private void resolve(Room room, Table t, long clock) {
        TownSquares.resolve(room, t);
        t.phase = "RESULT";
        t.deadline = clock + RESULT_MS;
    }

    /** The result was shown: who has a choice to make or something to sell gets a moment for it. */
    private void afterResult(Room room, Table t, long clock) {
        t.seats.values().forEach(seat -> seat.ask = null);
        t.phase = "DEAL";
        t.deadline = clock + (t.seats.values().stream().allMatch(s -> s.debts.isEmpty()) ? DEAL_MS : DEBT_MS);
        dealt(room, t, clock);
    }

    /** Goes on once nobody who is here has anything left to choose. */
    private void dealt(Room room, Table t, long clock) {
        if (t.phase.equals("DEAL") && t.seats.values().stream().noneMatch(s -> online(room, s.id) && (s.deal != null || !s.debts.isEmpty()))) {
            closeDeals(t, clock);
        }
        touch(room, t);
    }

    private void closeDeals(Table t, long clock) {
        for (Seat seat : t.seats.values()) if (seat.deal != null) TownDeals.close(t, seat, TownDeals.DEFAULT);
        for (Seat seat : t.seats.values()) TownTable.sellOut(t, seat);
        nextAuction(t, clock);
    }

    private void nextAuction(Table t, long clock) {
        t.auction = null;
        if (t.forAuction.isEmpty()) {
            nextRound(t, clock);
            return;
        }
        Auction auction = new Auction();
        auction.tile = t.forAuction.removeFirst();
        auction.bid = TownBoard.tile(auction.tile).price() / 2;
        auction.deadline = clock + AUCTION_MS;
        auction.latest = clock + AUCTION_MAX_MS;
        t.auction = auction;
        t.phase = "AUCTION";
        t.deadline = auction.deadline;
    }

    private void closeAuction(Table t, long clock) {
        Auction a = t.auction;
        Seat winner = a == null || a.bidder == null ? null : t.seats.get(a.bidder);
        if (winner != null && winner.cash >= a.bid) {
            winner.cash -= a.bid;
            own(t, a.tile, winner);
            event(t, "auctioned", Map.of("by", winner.id, "tile", a.tile, "price", a.bid));
            TownDeals.whole(t, winner, a.tile);
        } else if (a != null) {
            event(t, "unsold", Map.of("tile", a.tile));
        }
        nextAuction(t, clock);
    }

    private void nextRound(Table t, long clock) {
        t.round++;
        t.phase = "ROLL";
        t.deadline = clock + ROLL_MS;
        t.auction = null;
        for (Seat seat : t.seats.values()) {
            seat.dice = new int[] {0, 0};
            seat.rolled = false;
            seat.rerolled = false;
            seat.set = false;
            seat.nudge = 0;
            seat.played = false;
            seat.offered = false;
            seat.flying = false;
            seat.collector = null;
            seat.ask = null;
            seat.deal = null;
            if (seat.detained && ++seat.detainedRounds > DETENTION_ROUNDS) TownSquares.free(t, seat, "TIME");
        }
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private static Table table(Room room, Player player) {
        Table t = room.town.get(player.team);
        if (t == null || !t.seats.containsKey(player.userId)) throw new GameException("NO_TABLE", "You are not at a table");
        return t;
    }

    private static Table during(Room room, Player player, String... phases) {
        Table t = table(room, player);
        if (room.status != Status.RUNNING || !List.of(phases).contains(t.phase)) throw new GameException("NOT_YOUR_TURN", "Not now");
        return t;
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

}
