package com.erg.ergspringboot.elearning.internal.engagement;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Coins (xu) and gems (ngọc) of a student, pure (owner's rules 11/12/2026, numbers from the "Xu tri thức" design board).
 * A first hand-in earns {@link #PER_CORRECT} per correct answer, {@link #GOOD} from 80% or {@link #PERFECT} at 100% (not both)
 * and {@link #EARLY} when handed in before a due time. A redo that beats the best hand-in before it earns
 * {@link #RETRY_RATE} of a first hand-in's coins (owner 15/12/2026).
 * A hand-in the rank counts as rushed (too fast and below 8/10) earns nothing. Hand-ins earn at most
 * {@link #DAILY_CAP} a local day; streak rewards are outside the cap.
 */
final class WalletEngine {

    static final int PER_CORRECT = 2;
    static final int GOOD = 5;
    static final int PERFECT = 10;
    static final int EARLY = 3;
    static final double RETRY_RATE = 0.9;
    static final int DAILY_CAP = 100;
    /** Streak length -> coins; -> gems. Given each time a streak reaches the length. */
    static final Map<Integer, Integer> STREAK_COINS = Map.of(2, 10);
    /** Owner 16/12/2026: the coin streak moved from 3 days to 2; a streak row before this keeps the old rule (paid already). */
    static final Instant STREAK_COINS_FROM = OffsetDateTime.parse("2026-12-16T00:00:00+07:00").toInstant();
    /** Owner 24/12/2026: a gem at every 7th day of a streak (7, 14, 21...), not only the first 7. */
    static int streakGems(int length) {
        return length > 0 && length % 7 == 0 ? 1 : 0;
    }
    /** Owner 25/12/2026 (#289): the top player of a match of Phố Tri Thức earns a gem; a class gives this many a week (from Monday). */
    static final int GAME_GEMS_A_CLASS_WEEK = 10;

    /** The one food on sale: FOOD_COINS for PetEngine.FEED_FULLNESS, like a seed. shortcut: one item until the owner prices the others. */
    static final String FOOD = "food";
    static final int FOOD_COINS = 10;

    /** A wearable: its slot (one worn per slot) and its price in coins or gems. */
    record Item(String slot, int coins, int gems) { }

    /** Bought once, worn by every PET. Keys are the art folders (wear_<key>). */
    static final Map<String, Item> ITEMS = Map.of(
            "len", new Item("hat", 80, 0), "witch", new Item("hat", 180, 0), "crown", new Item("hat", 0, 2),
            "bow", new Item("hat", 60, 0), "glass", new Item("face", 150, 0), "scarf", new Item("neck", 70, 0),
            "sweater", new Item("body", 120, 0), "cape", new Item("body", 200, 0));

    /**
     * An egg on sale: its rarity (null: rolled), and its price. Legendary eggs only come out of the random one. The common egg must cost
     * less than the random one (erg-system#331). Owner 30/12/2026: every price went up, a day of work earns up to {@link #DAILY_CAP} and
     * an egg takes over a week to hatch; the weekly egg is off sale, its element told the one species inside.
     */
    record EggOffer(String rarity, int coins, int gems) { }

    /** On sale only on the days of {@link PetEngine#tetOnSale}. */
    static final String TET_EGG = "egg_tet";

    static final Map<String, EggOffer> EGGS = Map.of("egg_random", new EggOffer(null, 400, 0), "egg_c", new EggOffer("C", 250, 0),
            "egg_b", new EggOffer("B", 900, 0), "egg_a", new EggOffer("A", 0, 5), TET_EGG, new EggOffer(null, 600, 0));

    private WalletEngine() {
    }

    /** Coins of a first hand-in, before the daily cap. */
    static int first(int correct, double score10, boolean beforeDue, boolean rushed) {
        if (rushed) return 0;
        return PER_CORRECT * Math.max(0, correct) + (score10 >= 10 ? PERFECT : score10 >= 8 ? GOOD : 0) + (beforeDue ? EARLY : 0);
    }

    /** Coins of a redo: 90% of a first hand-in when it beats the best hand-in before it, else nothing. */
    static int redo(int correct, int bestBefore, double score10, boolean beforeDue, boolean rushed) {
        return correct > bestBefore ? (int) Math.round(RETRY_RATE * first(correct, score10, beforeDue, rushed)) : 0;
    }

    /**
     * Why a hand-in earned no coin, for the student's history (erg-system#338); null on a row that is not such a zero.
     * The ledger keeps no reason: it is read back from what the rules above leave at 0, in their order.
     */
    static String zeroReason(String kind, int coins, int correct, Integer bestBefore, int dayCoins) {
        boolean retry = "REDO".equals(kind) || "PRACTICE".equals(kind);
        if (coins != 0 || !retry && !"EARN".equals(kind)) return null;
        if (correct <= 0) return "NO_CORRECT";
        if (retry && bestBefore != null && correct <= bestBefore) return "NOT_BETTER";
        return dayCoins >= DAILY_CAP ? "DAILY_CAP" : "RUSHED";
    }

    /** What is left of a day's cap. */
    static int capped(int coins, int earnedThatDay) {
        return Math.max(0, Math.min(coins, DAILY_CAP - earnedThatDay));
    }
}
