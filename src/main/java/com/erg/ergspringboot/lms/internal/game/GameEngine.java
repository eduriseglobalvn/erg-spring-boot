package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lcms.quiz.publish.GradeResult;
import com.erg.ergspringboot.lms.internal.game.GameModel.AnswerRecord;
import com.erg.ergspringboot.lms.internal.game.GameModel.FeedItem;
import com.erg.ergspringboot.lms.internal.game.GameModel.Loot;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Question;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.lms.internal.game.GameModel.Round;
import com.erg.ergspringboot.lms.internal.game.GameModel.Screen;
import com.erg.ergspringboot.lms.internal.game.GameModel.Status;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.random.RandomGenerator;

/**
 * Rules of every game; which of them apply comes from its {@link GameDefinition}. No I/O, no clock, no DB: every method gets {@code now} and mutates the
 * room it is given. The caller serialises access per room (the room lock).
 */
public final class GameEngine {

    /** Grades one raw answer against its key; production passes {@code GradingEngine::grade}. */
    @FunctionalInterface
    public interface Grader {
        GradeResult grade(String kind, Object rawAnswer, Map<String, Object> answerKey, BigDecimal maxPoints);
    }

    /** A rule violation reported to the client as an {@code error} message. */
    public static final class GameException extends RuntimeException {
        private final String code;

        public GameException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private static final int ANSWER_INTERVAL_MS = 1000;
    /** Inside a round the client's feedback sets the pace. */
    private static final int ROUND_ANSWER_INTERVAL_MS = 300;
    private static final int MAX_FEED = 40;
    /** How many players a hack command offers to pick from. */
    static final int HACK_CHOICES = 5;
    private static final int MAX_RELAY_PER_SECOND = 20;
    static final int MIN_MINUTES = 5;
    static final int MAX_MINUTES = 30;

    private final GameBalance balance;
    private final Grader grader;
    private final RandomGenerator random;

    /** Doubling and tripling has no end: above this, a steal (coins times percent) and the sum of a team leave the int range and go negative. */
    static final int MAX_COINS = 50_000_000;

    public GameEngine(GameBalance balance, Grader grader, RandomGenerator random) {
        this.balance = balance;
        this.grader = grader;
        this.random = random;
    }

    // ---- players -------------------------------------------------------------------------------------------

    /** Adds (or returns) the player of a roster member; late joiners start at once when the game is running. */
    public Player join(Room room, String userId, long now) {
        Player existing = room.players.get(userId);
        if (existing != null) return existing;
        String name = room.roster.get(userId);
        if (name == null) throw new GameException("NOT_IN_CLASS", "Not a member of this room's class");
        boolean late = room.status == Status.RUNNING || room.status == Status.PAUSED;
        if (late && !room.rules.allowLateJoin()) throw new GameException("LATE_JOIN_CLOSED", "The game already started");
        if (!room.open() || room.status == Status.ENDING) throw new GameException("ROOM_CLOSED", "The room is closed");
        Player player = new Player();
        player.userId = userId;
        player.displayName = name;
        room.players.put(userId, player);
        room.lobbyDirty = true;
        room.stateDirty = true;
        if (room.status == Status.COUNTDOWN) player.screen = Screen.COUNTDOWN;
        if (late) beginPlayer(room, player, now);
        return player;
    }

    // ---- room lifecycle ------------------------------------------------------------------------------------

    public void startCountdown(Room room, long now) {
        if (room.status != Status.LOBBY) throw new GameException("BAD_STATE", "The game cannot start now");
        if (room.questions.isEmpty()) throw new GameException("NO_QUESTIONS", "The room has no playable questions");
        room.status = Status.COUNTDOWN;
        room.countdownEndsAt = now + balance.getCountdownMs();
        room.players.values().forEach(p -> p.screen = Screen.COUNTDOWN);
        room.stateDirty = true;
    }

    /** Advances time-driven phases. Returns true when the status changed (callers broadcast {@code room.phase}). */
    public boolean tick(Room room, long now) {
        if (room.status == Status.COUNTDOWN && now >= room.countdownEndsAt) {
            room.status = Status.RUNNING;
            room.startedAt = room.countdownEndsAt;
            room.clockZero = room.countdownEndsAt;
            room.endsAt = room.countdownEndsAt + room.durationMinutes * 60_000L;
            room.players.values().forEach(p -> beginPlayer(room, p, now));
            room.stateDirty = true;
            return true;
        }
        if (room.status == Status.RUNNING && now >= room.endsAt) {
            room.status = Status.ENDING;
            room.stateDirty = true;
            return true;
        }
        return false;
    }

    public void pause(Room room, long now) {
        if (room.status != Status.RUNNING) throw new GameException("BAD_STATE", "The game is not running");
        room.pausedRemainingMs = Math.max(0, room.endsAt - now);
        room.pausedAt = now;
        room.status = Status.PAUSED;
        room.stateDirty = true;
    }

    public void resume(Room room, long now) {
        if (room.status != Status.PAUSED) throw new GameException("BAD_STATE", "The game is not paused");
        room.endsAt = now + room.pausedRemainingMs;
        room.pausedRemainingMs = 0;
        room.clockZero += now - room.pausedAt;
        room.status = Status.RUNNING;
        room.stateDirty = true;
    }

    // ---- the host's choices --------------------------------------------------------------------------------

    /** Mode, group size, length and options; open until the host starts the game. */
    public void settings(Room room, String mode, int groupSize, int minutes, Map<String, String> options) {
        requireLobby(room);
        GameDefinition game = room.definition();
        if (!game.modes().containsKey(mode)) throw new GameException("BAD_SETTINGS", "Unknown mode");
        if (minutes < MIN_MINUTES || minutes > MAX_MINUTES) throw new GameException("BAD_SETTINGS", "Bad duration");
        Map<String, String> chosen = new LinkedHashMap<>();
        if (game.options() != null) {
            game.options().forEach((name, allowed) -> {
                String value = options.getOrDefault(name, allowed.get(0));
                if (!allowed.contains(value)) throw new GameException("BAD_SETTINGS", "Unknown value of " + name);
                chosen.put(name, value);
            });
        }
        List<Integer> sizes = game.sizes(mode);
        int size = sizes.isEmpty() ? 0 : sizes.contains(groupSize) ? groupSize : sizes.get(0);
        boolean regroup = !mode.equals(room.mode) || size != room.groupSize;
        room.mode = mode;
        room.groupSize = size;
        room.durationMinutes = minutes;
        room.options = chosen;
        if (regroup) shuffleTeams(room);
        room.stateDirty = true;
    }

    /** One minute more or less while the game runs. */
    public void addMinutes(Room room, int minutes, long now) {
        if (Math.abs(minutes) != 1) throw new GameException("BAD_SETTINGS", "One minute at a time");
        long change = minutes * 60_000L;
        long most = MAX_MINUTES * 60_000L;
        if (room.status == Status.RUNNING) {
            room.endsAt = now + Math.clamp(room.endsAt - now + change, 0, most);
        } else if (room.status == Status.PAUSED) {
            room.pausedRemainingMs = Math.clamp(room.pausedRemainingMs + change, 0, most);
        } else {
            throw new GameException("BAD_STATE", "The game is not running");
        }
        room.stateDirty = true;
    }

    // ---- groups --------------------------------------------------------------------------------------------

    /** Draws all groups again from the players who are connected, as equal as possible; nobody is left alone. */
    public void shuffleTeams(Room room) {
        requireLobby(room);
        room.teamsFixed = false;
        room.teamsDirty = true;
        List<Player> present = new ArrayList<>();
        for (Player p : room.players.values()) {
            p.team = 0;
            if (room.connections.containsKey(p.userId)) present.add(p);
        }
        if (room.groupSize == 0) return;
        Collections.shuffle(present, random);
        // Pairs: an odd one makes a trio. Bigger groups: as close to the wanted size as
        // the class allows, and never more than one over it.
        int groups = room.groupSize == 2 ? present.size() / 2 : Math.max(Math.round((float) present.size() / room.groupSize),
                Math.ceilDiv(present.size(), room.groupSize + 1));
        for (int i = 0; i < present.size(); i++) present.get(i).team = i % Math.max(1, groups) + 1;
    }

    /** Somebody came or left. In the lobby the groups are drawn again, unless the host already arranged them. */
    public void presenceChanged(Room room) {
        room.teamsDirty = true;
        room.playersDirty = true;
        if (room.groupSize == 0 || !room.open()) return;
        if (room.status == Status.LOBBY && !room.teamsFixed) {
            shuffleTeams(room);
            return;
        }
        for (Player p : room.players.values()) {
            if (p.team == 0 && room.connections.containsKey(p.userId)) p.team = smallestTeam(room);
        }
    }

    public void moveToTeam(Room room, String playerId, int team) {
        requireLobby(room);
        Player player = room.players.get(playerId);
        boolean known = team > 0 && room.players.values().stream().anyMatch(p -> p.team == team);
        if (player == null || !known) throw new GameException("BAD_TEAM", "No such player or group");
        player.team = team;
        room.teamsFixed = true;
        room.teamsDirty = true;
        room.stateDirty = true;
    }

    private static int smallestTeam(Room room) {
        Map<Integer, Integer> sizes = new TreeMap<>();
        for (Player p : room.players.values()) if (p.team > 0) sizes.merge(p.team, 1, Integer::sum);
        return sizes.entrySet().stream().min(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(1);
    }

    /** May this message be passed on to the player's group? Clients send a few a second; the rest is dropped. */
    public boolean relay(Room room, Player player, long now) {
        if (room.status != Status.RUNNING || player.team == 0) return false;
        if (now - player.relayWindow >= 1000) {
            player.relayWindow = now;
            player.relayed = 0;
        }
        return ++player.relayed <= MAX_RELAY_PER_SECOND;
    }

    /** Host ends the game early: ENDING now, {@link #finish} computes the result. */
    public void requestEnd(Room room, long now) {
        if (!room.open() || room.status == Status.ENDING) return;
        if (room.status == Status.LOBBY || room.status == Status.COUNTDOWN) {
            room.status = Status.CANCELLED;
            room.endedAt = now;
            room.finalRows = new ArrayList<>();
            room.players.values().forEach(p -> p.screen = Screen.ENDED);
            room.stateDirty = true;
            return;
        }
        room.status = Status.ENDING;
        room.stateDirty = true;
    }

    /** ENDING to ENDED: answers not submitted are simply not counted; freezes ranks into {@link Room#finalRows}. */
    public void finish(Room room, long now) {
        if (room.status != Status.ENDING) return;
        room.status = Status.ENDED;
        room.endedAt = now;
        room.endsAt = Math.min(room.endsAt, now);
        room.pausedRemainingMs = 0;
        List<Player> ranked = GameViews.ranking(room);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) rows.add(GameViews.finalRow(ranked.get(i), i + 1));
        room.finalRows = rows;
        room.players.values().forEach(p -> p.screen = Screen.ENDED);
        room.stateDirty = true;
    }

    // ---- play ----------------------------------------------------------------------------------------------

    private void beginPlayer(Room room, Player player, long now) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < room.questions.size(); i++) order.add(i);
        if ("RANDOM".equals(room.rules.questionOrder())) Collections.shuffle(order, random);
        player.queue = order;
        if (player.password == null) player.password = GameBalance.PASSWORDS.get(random.nextInt(GameBalance.PASSWORDS.size()));
        GameDefinition game = room.definition();
        if (game.progress() != null) {
            player.progressBudget = game.progress().burst();
            player.progressAt = now;
        }
        if (game.rounds() == null && !game.turnBased()) showNext(room, player, now);
        else player.screen = Screen.PLAYING;
    }

    private void showNext(Room room, Player player, long now) {
        if (player.queue.isEmpty()) player.queue.addAll(player.everWrong);
        if (player.queue.isEmpty()) {
            player.current = -1;
            player.screen = Screen.DONE_WAITING;
            return;
        }
        player.current = player.queue.remove(0);
        player.screen = Screen.QUESTION;
        player.questionShownAt = now;
        player.slots = new ArrayList<>();
        player.pickedSlot = -1;
    }

    /** The client reports where its player is. Only the best counts, and it cannot grow faster than the game allows. */
    public void progress(Room room, Player player, int value, int stage, int lives, String activity, long now) {
        GameDefinition.Progress limits = room.definition().progress();
        if (limits == null) throw new GameException("UNKNOWN_TYPE", "This game has no progress");
        if (room.status != Status.RUNNING) return;
        double earned = (now - player.progressAt) * limits.perSecond() / 1000;
        player.progressBudget = Math.min(limits.burst(), player.progressBudget + earned);
        player.progressAt = now;
        player.value = Math.clamp(value, 0, player.score + (int) player.progressBudget);
        if (player.value > player.score) {
            player.progressBudget -= player.value - player.score;
            player.score = player.value;
            room.boardDirty = true;
        }
        player.stage = Math.clamp(stage, 0, 999);
        player.lives = Math.clamp(lives, 0, 9);
        player.activity = activity.length() > 16 ? "" : activity;
        room.playersDirty = true;
        room.stateDirty = true;
    }

    /** Opens a set of questions. Asking again while one is open changes nothing: the first reply may have got lost. */
    public void openRound(Room room, Player player, String kind, long now) {
        requireRunning(room, now);
        Map<String, Integer> rounds = room.definition().rounds();
        Integer total = rounds == null ? null : rounds.get(kind);
        if (total == null) throw new GameException("BAD_ROUND", "This game has no such round");
        if (inRound(player)) return;
        Round round = new Round();
        round.no = player.round == null ? 1 : player.round.no + 1;
        round.kind = kind;
        round.total = total;
        round.open = true;
        player.round = round;
        showNext(room, player, now);
        room.playersDirty = true;
        room.stateDirty = true;
    }

    private static boolean inRound(Player player) {
        return player.round != null && player.round.open;
    }

    /** Grades an answer and returns the {@code answer.result} payload. */
    public Map<String, Object> answer(Room room, Player player, String questionId, Object raw, long now) {
        requireRunning(room, now);
        if (player.screen != Screen.QUESTION || player.current < 0
                || !room.questions.get(player.current).id.equals(questionId)) {
            throw new GameException("NOT_CURRENT_QUESTION", "This is not your current question");
        }
        boolean inRound = inRound(player);
        if (now - player.lastAnswerAt < (inRound ? ROUND_ANSWER_INTERVAL_MS : ANSWER_INTERVAL_MS)) throw new GameException("RATE_LIMITED", "Too many answers");
        player.lastAnswerAt = now;
        Question q = room.questions.get(player.current);
        GradeResult graded = grader.grade(q.kind, raw, q.answerKey, q.points);
        boolean correct = Boolean.TRUE.equals(graded.correct());
        int attempt = player.attempts.merge(player.current, 1, Integer::sum);
        player.answered++;
        player.log.add(new AnswerRecord(q.id, attempt, correct, (int) Math.min(Integer.MAX_VALUE, now - player.questionShownAt)));
        int[] stats = room.questionStats.computeIfAbsent(q.id, k -> new int[2]);
        stats[0]++;
        int stars = 0;
        Integer requeue = null;
        if (correct) {
            player.streak++;
            player.longestStreak = Math.max(player.longestStreak, player.streak);
            player.correct++;
        }
        if (correct && inRound) {
            // Rounds go on as long as the game does: an answered question returns at the end of the queue.
            player.queue.add(player.current);
            player.screen = Screen.EXPLAIN;
        } else if (correct) {
            // A right answer pays nothing by itself: it opens a box, and the box is the whole reward.
            // The questions go round until the clock stops: nobody sits out with a vault others can still rob.
            player.queue.add(player.current);
            boolean firewallOn = player.streak >= balance.getFirewallStreak();
            if (firewallOn && !player.firewall) feed(room, now, player.displayName + " đúng " + balance.getFirewallStreak() + " câu liên tiếp", "firewall");
            player.firewall = firewallOn;
            player.slots = rollSlots(room.rules.allowHack() && !GameViews.hackTargets(room, player).isEmpty());
            player.pickedSlot = -1;
            player.screen = Screen.LOOT_PICK;
        } else {
            stats[1]++;
            player.streak = 0;
            player.firewall = false;
            player.everWrong.add(player.current);
            player.queue.add(Math.min(balance.getRequeueAfter(), player.queue.size()), player.current);
            requeue = balance.getRequeueAfter();
            player.screen = Screen.EXPLAIN;
        }
        if (inRound) player.round.marks.add(correct);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("questionId", q.id);
        result.put("correct", correct);
        result.put("correctAnswer", correct || room.rules.showSolution() ? q.answerKey : null);
        result.put("solution", room.rules.showSolution() ? solution(q, correct) : "");
        result.put("starsGained", stars);
        result.put("me", GameViews.playerState(room, player));
        if (requeue != null) result.put("requeueAfter", requeue);
        if (inRound) result.put("round", GameViews.round(player.round));
        player.lastResult = result;
        room.boardDirty = true;
        room.playersDirty = true;
        room.stateDirty = true;
        return result;
    }

    /** Opens one of the 3 packets and returns the {@code loot.result} payload (all 3 revealed). */
    public Map<String, Object> pick(Room room, Player player, int slot, long now) {
        requireRunning(room, now);
        if (player.screen != Screen.LOOT_PICK) throw new GameException("NOT_LOOT_PICK", "No packets to open");
        if (slot < 0 || slot >= player.slots.size()) throw new GameException("BAD_SLOT", "Slot must be 0-2");
        Loot picked = player.slots.get(slot);
        player.pickedSlot = slot;
        if ("DOUBLE".equals(picked.kind()) || "TRIPLE".equals(picked.kind())) {
            picked = new Loot(picked.kind(), player.coins * ("DOUBLE".equals(picked.kind()) ? 1 : 2));
            player.slots.set(slot, picked);
        }
        player.coins = Math.min(MAX_COINS, player.coins + picked.coins());
        List<Player> targets = "HACK_COMMAND".equals(picked.kind()) ? GameViews.hackTargets(room, player) : List.of();
        player.screen = Screen.LOOT_RESULT;
        player.hackResult = null;
        // One possible victim is hacked at once; with more the player picks one of the richest.
        if (targets.size() == 1) aim(player, targets.get(0));
        if (targets.size() > 1) {
            player.hackChoices = targets.stream().limit(HACK_CHOICES).map(p -> p.userId).toList();
            player.screen = Screen.HACK_TARGET;
        }
        if ("VAULT".equals(picked.kind()) || "BIG_WALLET".equals(picked.kind())) {
            feed(room, now, player.displayName + " mở được +" + picked.coins() + " xu", "loot");
        }
        List<Map<String, Object>> slots = new ArrayList<>();
        for (Loot loot : player.slots) slots.add(Map.of("kind", loot.kind(), "coins", loot.coins()));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pickedSlot", slot);
        result.put("slots", slots);
        result.put("me", GameViews.playerState(room, player));
        if (player.screen == Screen.HACK_GUESS) result.put("hackGuess", GameViews.hackGuess(room, player));
        if (player.screen == Screen.HACK_TARGET) result.put("hackTargets", GameViews.hackChoices(room, player));
        room.boardDirty = true;
        room.stateDirty = true;
        return result;
    }

    /** Sets the word others must guess; open until the game runs, afterwards the word stays. */
    public void password(Room room, Player player, String word) {
        if (!GameBalance.PASSWORDS.contains(word)) throw new GameException("BAD_PASSWORD", "Unknown password");
        if (room.status != Status.LOBBY && room.status != Status.COUNTDOWN) throw new GameException("BAD_STATE", "The game already started");
        player.password = word;
        room.stateDirty = true;
    }

    /** The player picks whom the hack command goes for; returns the guess to make. */
    public Map<String, Object> hackAim(Room room, Player player, String targetId, long now) {
        requireRunning(room, now);
        if (player.screen != Screen.HACK_TARGET) throw new GameException("NOT_HACKING", "No hack command to aim");
        Player target = room.players.get(targetId);
        if (target == null || !player.hackChoices.contains(targetId)) throw new GameException("BAD_TARGET", "Not one of the choices");
        aim(player, target);
        room.stateDirty = true;
        return GameViews.hackGuess(room, player);
    }

    /** Hides the victim's word among others and puts the player on the guess. */
    private void aim(Player player, Player target) {
        List<String> options = new ArrayList<>(GameBalance.PASSWORDS);
        options.remove(target.password);
        Collections.shuffle(options, random);
        options = new ArrayList<>(options.subList(0, Math.min(options.size(), balance.getGuessOptions() - 1)));
        options.add(random.nextInt(options.size() + 1), target.password);
        player.hackTarget = target.userId;
        player.guessOptions = options;
        player.screen = Screen.HACK_GUESS;
    }

    /** One guess at the victim's word: right moves a share of their coins, wrong moves nothing. */
    public Map<String, Object> hackGuess(Room room, Player player, int option, long now) {
        requireRunning(room, now);
        if (player.screen != Screen.HACK_GUESS) throw new GameException("NOT_HACKING", "No password to guess");
        if (option < 0 || option >= player.guessOptions.size()) throw new GameException("BAD_OPTION", "No such option");
        Player target = room.players.get(player.hackTarget);
        boolean right = target != null && player.guessOptions.get(option).equals(target.password);
        int amount = right ? target.coins * balance.getStealPercent() / 100 : 0;
        if (right) {
            target.coins -= amount;
            player.coins = Math.min(MAX_COINS, player.coins + amount);
            room.hackWins++;
            feed(room, now, player.displayName + " hack " + target.displayName + " lấy " + amount + " xu", "hack");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("correct", right);
        result.put("amount", amount);
        result.put("targetId", player.hackTarget);
        result.put("targetName", target == null ? "" : target.displayName);
        result.put("me", GameViews.playerState(room, player));
        player.hackResult = result;
        player.screen = Screen.LOOT_RESULT;
        room.boardDirty = true;
        room.stateDirty = true;
        return result;
    }

    /** Leaves the explanation or loot-result screen. Returns true when a new screen is shown. */
    public boolean next(Room room, Player player, long now) {
        if (room.status != Status.RUNNING) return false;
        if (player.screen != Screen.EXPLAIN && player.screen != Screen.LOOT_RESULT && player.screen != Screen.DONE_WAITING) {
            return false;
        }
        if (inRound(player) && player.round.marks.size() >= player.round.total) {
            player.round.open = false;
            player.current = -1;
            player.screen = Screen.PLAYING;
            room.playersDirty = true;
        } else {
            showNext(room, player, now);
        }
        room.stateDirty = true;
        return true;
    }

    /** Three boxes, each rolled by itself; only the opened one is ever shown. */
    List<Loot> rollSlots(boolean allowHack) {
        return new ArrayList<>(List.of(gift(allowHack), gift(allowHack), gift(allowHack)));
    }

    private Loot gift(boolean allowHack) {
        int total = 0;
        for (String kind : GameBalance.GIFT_ORDER) total += balance.weight(kind, allowHack);
        int roll = random.nextInt(total);
        for (String kind : GameBalance.GIFT_ORDER) {
            roll -= balance.weight(kind, allowHack);
            if (roll < 0) return new Loot(kind, balance.coinsOf(kind));
        }
        return new Loot("SCRAP", balance.coinsOf("SCRAP"));
    }

    private static void requireLobby(Room room) {
        if (room.status != Status.LOBBY) throw new GameException("BAD_STATE", "The game already started");
    }

    private void requireRunning(Room room, long now) {
        if (room.status == Status.PAUSED) throw new GameException("ROOM_PAUSED", "The game is paused");
        if (room.status != Status.RUNNING || now >= room.endsAt) throw new GameException("ROOM_NOT_RUNNING", "The game is not running");
    }

    private static String solution(Question q, boolean correct) {
        String first = correct ? q.solutionCorrect : q.solutionIncorrect;
        String second = correct ? q.solutionIncorrect : q.solutionCorrect;
        return first != null && !first.isBlank() ? first : second == null ? "" : second;
    }

    private void feed(Room room, long now, String text, String tone) {
        room.feed.add(new FeedItem(now, text, tone));
        if (room.feed.size() > MAX_FEED) room.feed.remove(0);
    }
}
