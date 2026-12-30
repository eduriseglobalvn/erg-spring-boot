package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantLock;

/** In-memory state of a game room. Public mutable fields on purpose: Jackson snapshots them to Redis. */
public final class GameModel {

    private GameModel() { }

    public static final String GAME_TYPE_HACK = "HACK";

    public enum Status { LOBBY, COUNTDOWN, RUNNING, PAUSED, ENDING, ENDED, CANCELLED }

    public enum Screen { LOBBY, COUNTDOWN, QUESTION, EXPLAIN, LOOT_PICK, LOOT_RESULT, HACK_TARGET, HACK_GUESS, DONE_WAITING, PLAYING, ENDED }

    public record Rules(boolean allowHack, boolean emergencyPatch, boolean showLeaderboard, boolean showSolution,
                        boolean allowLateJoin, String questionOrder) { }

    public record Loot(String kind, int coins) { }

    public record FeedItem(long at, String text, String tone) { }

    /**
     * One live subscriber of the room topic. {@code pending} is filled under the room lock and emptied by one thread at
     * a time under {@code sending}, so frames leave in {@code seq} order and a stuck socket holds up nobody else's.
     */
    public record Conn(String userId, boolean host, RealtimeSink sink, Queue<Out> pending, ReentrantLock sending) {
        public Conn(String userId, boolean host, RealtimeSink sink) {
            this(userId, host, sink, new ConcurrentLinkedQueue<>(), new ReentrantLock());
        }

        /** A client drops a frame older than the last it saw, so whoever is already writing also writes what others queue meanwhile. */
        void flush() {
            while (!pending.isEmpty() && sending.tryLock()) {
                try {
                    for (Out message = pending.poll(); message != null; message = pending.poll()) {
                        if (message.json() == null) sink.close();
                        else sink.send(message.json());
                    }
                } finally {
                    sending.unlock();
                }
            }
        }
    }

    /** A serialized message waiting to be written once the room lock is released. */
    public record Out(Conn conn, String json) { }

    public record AnswerRecord(String questionId, int attemptNo, boolean correct, int answeredMs) { }

    /** A set of questions the client asked for; stays on the player, closed, until the next one opens. */
    public static class Round {
        /** Counts the rounds of this player, so a client that lost messages can tell an old round from a new one. */
        public int no;
        public String kind;
        public int total;
        public List<Boolean> marks = new ArrayList<>();
        public boolean open;
    }

    /** A playable question: {@code payload} is what clients get; answer key and solutions never leave the server early. */
    public static class Question {
        /** Unique in the room; differs from {@link #sourceId} when two quizzes use one id. */
        public String id;
        /** Id, quiz and version the question was published with: what an answer is saved under. */
        public String sourceId;
        public String quizId;
        public String quizVersionId;
        public String kind;
        public String title;
        public BigDecimal points;
        public Map<String, Object> payload;
        public Map<String, Object> answerKey;
        public String solutionCorrect;
        public String solutionIncorrect;
    }

    public static class Player {
        public String userId;
        public String displayName;
        public int stars;
        public int coins;
        public int streak;
        public int longestStreak;
        public boolean firewall;
        public int correct;
        public int answered;
        public Screen screen = Screen.LOBBY;
        /** Index in {@link Room#questions} of the question on screen, -1 when none. */
        public int current = -1;
        public List<Integer> queue = new ArrayList<>();
        public Set<Integer> everWrong = new LinkedHashSet<>();
        public Map<Integer, Integer> attempts = new LinkedHashMap<>();
        public List<Loot> slots = new ArrayList<>();
        public int pickedSlot = -1;
        /** The word others must guess to take coins from this player. */
        public String password;
        public String hackTarget;
        /** Whom the player may pick for a hack command, richest first. */
        public List<String> hackChoices = new ArrayList<>();
        public List<String> guessOptions = new ArrayList<>();
        /** Result of the last guess, so a reconnect can show it again. */
        public Map<String, Object> hackResult;
        public long lastAnswerAt;
        public long questionShownAt;
        public Map<String, Object> lastResult;
        public List<AnswerRecord> log = new ArrayList<>();
        public Round round;
        /** Progress as the client reports it: now, and the best so far, which is the score. */
        public int value;
        public int score;
        public int stage;
        /** Shown to the host as reported: lives left and what the player is doing. */
        public int lives;
        public String activity = "";
        public double progressBudget;
        public long progressAt;
        /** Group number from 1; 0 without a group. */
        public int team;
        public transient long relayWindow;
        public transient int relayed;

        public int total() {
            return stars + coins + score;
        }
    }

    public static class Room {
        public String id;
        public String tenantId;
        public String gameType = GAME_TYPE_HACK;
        public String code;
        public String quizId;
        public String quizVersionId;
        /** Every quiz the questions come from, in the order picked; quizId and quizVersionId are the first. */
        public List<String> quizIds = new ArrayList<>();
        public List<String> quizTitles = new ArrayList<>();
        public List<String> quizVersionIds = new ArrayList<>();
        /** ALL or CLASS_WRONG. */
        public String questionSet = "ALL";
        public String quizTitle;
        public String classId;
        public String className;
        public String hostUserId;
        public Status status = Status.LOBBY;
        /** A teacher's trial match ({@link GamePractice}): no class, no code, nothing of it is kept. */
        public boolean practice;
        public Rules rules;
        public String mode = GameDefinition.SOLO;
        /** Players per group; 0 when everybody plays alone. */
        public int groupSize;
        public Map<String, String> options = new LinkedHashMap<>();
        /** The host arranged the groups by hand: newcomers are added, nobody is moved any more. */
        public boolean teamsFixed;
        public int durationMinutes;
        public long createdAt;
        public long startedAt;
        public long endedAt;
        public long countdownEndsAt;
        public long endsAt;
        public long pausedRemainingMs;
        public long pausedAt;
        /** Zero of the clock that moves things in the game: the start, pushed back by every pause. */
        public long clockZero;
        public long seq;
        public int hackWins;
        /** Groups of the SEA game, by group number. */
        public Map<Integer, SeaEngine.Table> sea = new LinkedHashMap<>();
        public List<Question> questions = new ArrayList<>();
        /** userId to display name of the class at creation time; only these users may join. */
        public Map<String, String> roster = new LinkedHashMap<>();
        public Map<String, Player> players = new LinkedHashMap<>();
        /** questionId to {answered, wrong} over all players, for the host's class stats. */
        public Map<String, int[]> questionStats = new LinkedHashMap<>();
        public List<Map<String, Object>> finalRows;
        /** Fields of the DIG game, by player. */
        public Map<String, DigEngine.Field> dig = new LinkedHashMap<>();
        /** Tables of a turn-based game, by group number. */
        public Map<Integer, TownTable.Table> town = new LinkedHashMap<>();

        public transient ReentrantLock lock = new ReentrantLock();
        public transient Map<String, Conn> connections = new ConcurrentHashMap<>();
        public transient List<Out> outbox = new ArrayList<>();
        public transient List<FeedItem> feed = new ArrayList<>();
        public transient boolean lobbyDirty;
        public transient boolean boardDirty;
        public transient boolean stateDirty;
        public transient boolean playersDirty;
        public transient boolean teamsDirty;
        public transient long lastPlayersAt;
        public transient long lastBoardAt;
        public transient boolean digCrowdDirty;
        public transient long lastDigCrowdAt;
        public transient long lastStatsAt;
        public transient long lastFeedAt;
        public transient long lastSnapshotAt;
        public transient boolean persisted;
        /** Mazes of the POP game by group number; dealt again each round, so they are not saved. */
        public transient Map<Integer, PopEngine.Table> pop = new LinkedHashMap<>();

        public GameDefinition definition() {
            return GameDefinition.of(gameType);
        }

        public boolean open() {
            return status != Status.ENDED && status != Status.CANCELLED;
        }
    }
}
