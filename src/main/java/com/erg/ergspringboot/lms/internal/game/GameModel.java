package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/** In-memory state of a game room. Public mutable fields on purpose: Jackson snapshots them to Redis. */
public final class GameModel {

    private GameModel() { }

    public static final String GAME_TYPE_HACK = "HACK";

    public enum Status { LOBBY, COUNTDOWN, RUNNING, PAUSED, ENDING, ENDED, CANCELLED }

    public enum Screen { LOBBY, COUNTDOWN, QUESTION, EXPLAIN, DONE_WAITING, PLAYING, ENDED }

    public record Rules(boolean allowHack, boolean emergencyPatch, boolean showLeaderboard, boolean showSolution,
                        boolean allowLateJoin, String questionOrder) { }

    /** One of the 3 doors of a machine in the firewall game: its lock is a question the owner got right. */
    public static class Door {
        /** Index in {@link Room#questions}, -1 while the door is empty. */
        public int q = -1;
        public boolean broken;
    }

    /** A question answered wrong: it may be patched once {@code after} answers have gone by. */
    public record Hole(int q, int after) { }

    /** Points taken from a door; answering {@code q} right again gets them back. */
    public record Theft(String by, String byName, int q, int amount, int door) { }

    /** What the question on screen is for: DECODE, PATCH, HACK, STORE, RECOVER or SERVER. */
    public record Action(String kind, String target, int door, int item, int q) { }

    public record FeedItem(long at, String text, String tone) { }

    /** One live subscriber of the room topic; {@code sink} may be written from any thread. */
    public record Conn(String userId, boolean host, RealtimeSink sink) { }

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
        public String id;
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
        /** Firewall game: points stored away, which nobody can take. */
        public int stars;
        /** Firewall game: points not stored yet, which a hack can take. */
        public int coins;
        public int streak;
        public int longestStreak;
        public int correct;
        public int answered;
        public Screen screen = Screen.LOBBY;
        /** Index in {@link Room#questions} of the question on screen, -1 when none. */
        public int current = -1;
        public List<Integer> queue = new ArrayList<>();
        public Set<Integer> everWrong = new LinkedHashSet<>();
        public Map<Integer, Integer> attempts = new LinkedHashMap<>();
        public List<Door> doors = new ArrayList<>(List.of(new Door(), new Door(), new Door()));
        public List<Hole> holes = new ArrayList<>();
        public List<Theft> thefts = new ArrayList<>();
        /** Questions answered right, oldest first: what storing asks again. */
        public List<Integer> solved = new ArrayList<>();
        public Action action;
        /** Machines this player may hack, chosen when they come back to their own machine. */
        public List<String> targets = new ArrayList<>();
        public long shieldUntil;
        public String lastAttacker;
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
        /** Somebody else changed this player's machine: send them the state. */
        public transient boolean refresh;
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
        /** ALL or CLASS_WRONG. */
        public String questionSet = "ALL";
        public String quizTitle;
        public String classId;
        public String className;
        public String hostUserId;
        public Status status = Status.LOBBY;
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
        public List<Question> questions = new ArrayList<>();
        /** userId to display name of the class at creation time; only these users may join. */
        public Map<String, String> roster = new LinkedHashMap<>();
        public Map<String, Player> players = new LinkedHashMap<>();
        /** questionId to {answered, wrong} over all players, for the host's class stats. */
        public Map<String, int[]> questionStats = new LinkedHashMap<>();
        /** Firewall game: the central server of the last minutes, its locks and who broke them. */
        public List<Integer> serverLocks = new ArrayList<>();
        public List<Integer> serverBroken = new ArrayList<>();
        public List<String> serverBreakers = new ArrayList<>();
        public int hacks;
        public List<Map<String, Object>> finalRows;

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
        public transient long lastStatsAt;
        public transient long lastFeedAt;
        public transient long lastSnapshotAt;
        public transient boolean persisted;

        public GameDefinition definition() {
            return GameDefinition.of(gameType);
        }

        public boolean open() {
            return status != Status.ENDED && status != Status.CANCELLED;
        }
    }
}
