package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.PopEngine.CRATE;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.FLOOR;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.H;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.W;

import com.erg.ergspringboot.lms.internal.game.PopEngine.Kernel;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Pawn;
import com.erg.ergspringboot.lms.internal.game.PopEngine.Table;
import com.erg.ergspringboot.lms.internal.game.PracticeBot.Say;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.random.RandomGenerator;

/**
 * How a {@link PracticeBot} runs about in the maze of Đại Chiến Bóng Nước: out of the way of a splash first, then a
 * balloon where it breaks something and leaves a way out, otherwise towards the next thing worth having. Slower than
 * a player can be.
 */
final class PracticePopMoves {

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int STEP_MS = 250;
    private static final int STEP_SPREAD_MS = 90;
    /** Steps the bot surely makes before a balloon it just dropped bursts. */
    private static final int WAY_OUT = 4;
    /** One look in so many at a rival in reach ends in a balloon. */
    private static final int MERCY = 2;

    private final RandomGenerator random;
    private long nextAt;

    PracticePopMoves(RandomGenerator random) {
        this.random = random;
    }

    Say next(Table t, Pawn me, long clock) {
        if (clock < nextAt) return null;
        nextAt = clock + STEP_MS + random.nextInt(STEP_SPREAD_MS);
        int here = me.y * W + me.x;
        boolean[] splash = splashes(t);
        if (splash[here]) return step(path(t, here, cell -> true, cell -> !splash[cell], W * H));
        // A golden chest beside the bot: a bump opens it, and the question that follows is the bot's to answer.
        for (int[] side : SIDES) {
            int chest = beside(here, side);
            if (chest >= 0 && t.cells[chest] == PopEngine.CHEST) return new Say("pop.move", Map.of("x", chest % W, "y", chest / W));
        }
        if (me.out == 0 && worth(t, me, here)) {
            boolean[] mine = splash.clone();
            splash(t, here, me.reach, mine);
            if (path(t, here, cell -> true, cell -> !mine[cell], WAY_OUT) != null) return new Say("pop.drop", Map.of());
        }
        return step(path(t, here, cell -> !splash[cell],
                cell -> t.items.containsKey(cell) || breaks(t, cell, me.reach) || rival(t, me, cell, 1) || atChest(t, cell), W * H));
    }

    private static Say step(int[] to) {
        return to == null ? null : new Say("pop.move", Map.of("x", to[0], "y", to[1]));
    }

    private boolean worth(Table t, Pawn me, int here) {
        return breaks(t, here, me.reach) || rival(t, me, here, me.reach) && random.nextInt(MERCY) == 0;
    }

    /** Every square some balloon on the board will reach, and those under water now. */
    private static boolean[] splashes(Table t) {
        boolean[] splash = new boolean[W * H];
        for (Kernel kernel : t.kernels) splash(t, kernel.cell, kernel.reach, splash);
        for (int cell : t.blasts.keySet()) splash[cell] = true;
        return splash;
    }

    private static void splash(Table t, int from, int reach, boolean[] splash) {
        splash[from] = true;
        for (int[] side : SIDES) {
            int cell = from;
            for (int i = 0; i < reach; i++) {
                cell = beside(cell, side);
                if (cell < 0 || PopEngine.solid(t.cells[cell])) break;
                splash[cell] = true;
                if (t.cells[cell] == CRATE) break;
            }
        }
    }

    private static boolean breaks(Table t, int from, int reach) {
        boolean[] splash = new boolean[W * H];
        splash(t, from, reach, splash);
        for (int cell = 0; cell < splash.length; cell++) if (splash[cell] && t.cells[cell] == CRATE) return true;
        return false;
    }

    private static boolean atChest(Table t, int from) {
        for (int[] side : SIDES) {
            int cell = beside(from, side);
            if (cell >= 0 && t.cells[cell] == PopEngine.CHEST) return true;
        }
        return false;
    }

    private static boolean rival(Table t, Pawn me, int from, int reach) {
        boolean[] splash = new boolean[W * H];
        splash(t, from, reach, splash);
        return t.pawns.values().stream().anyMatch(pawn -> pawn != me && pawn.up() && splash[pawn.y * W + pawn.x]);
    }

    /** The first step of the shortest way over {@code open} squares to a square that is a {@code goal}; null without one in {@code most} steps. */
    private static int[] path(Table t, int from, IntPredicate open, IntPredicate goal, int most) {
        int[] first = new int[W * H];
        int[] steps = new int[W * H];
        Arrays.fill(first, -1);
        first[from] = from;
        Deque<Integer> queue = new ArrayDeque<>();
        queue.add(from);
        while (!queue.isEmpty()) {
            int cell = queue.poll();
            if (steps[cell] >= most) continue;
            for (int[] side : SIDES) {
                int next = beside(cell, side);
                boolean free = next >= 0 && first[next] < 0 && t.cells[next] == FLOOR && !t.blasts.containsKey(next) && open.test(next)
                        && t.kernels.stream().noneMatch(kernel -> kernel.cell == next);
                if (!free) continue;
                first[next] = cell == from ? next : first[cell];
                steps[next] = steps[cell] + 1;
                if (goal.test(next)) return new int[] {first[next] % W, first[next] / W};
                queue.add(next);
            }
        }
        return null;
    }

    private static int beside(int cell, int[] side) {
        int x = cell % W + side[0];
        int y = cell / W + side[1];
        return x < 0 || y < 0 || x >= W || y >= H ? -1 : y * W + x;
    }
}
