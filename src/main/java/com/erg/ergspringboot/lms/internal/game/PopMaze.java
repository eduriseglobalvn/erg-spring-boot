package com.erg.ergspringboot.lms.internal.game;

import static com.erg.ergspringboot.lms.internal.game.PopEngine.CRATE;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.FLOOR;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.H;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.W;
import static com.erg.ergspringboot.lms.internal.game.PopEngine.WALL;

import java.util.random.RandomGenerator;

/** The mazes of Đại Chiến Bóng Nước ({@link PopEngine}): where walls, crates and seats are when a round starts. */
final class PopMaze {

    static final int LAYOUTS = 4;

    static final int[][] SEAT_SPOTS = {{0, 0}, {W - 1, H - 1}, {W - 1, 0}, {0, H - 1}, {W / 2, 0}, {W / 2, H - 1}};
    /** Share of the free squares that start with a crate, by layout: room to run, as the boards are seen from near. */
    private static final double[] CRATE_SHARE = {0.45, 0.38, 0.42, 0.35};

    private PopMaze() { }

    /** Fills the squares with the walls of the round's layout and freshly scattered crates. */
    static void lay(char[] cells, int round, RandomGenerator random) {
        int layout = round % LAYOUTS;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                char cell = wall(layout, x, y) ? WALL : FLOOR;
                if (cell == FLOOR && !nearSeat(x, y) && random.nextDouble() < CRATE_SHARE[layout]) cell = CRATE;
                cells[y * W + x] = cell;
            }
        }
    }

    /** Four mazes that take turns, so two rounds in a row never play alike. */
    static boolean wall(int layout, int x, int y) {
        return switch (layout) {
            case 0 -> x % 2 == 1 && y % 2 == 1;
            case 1 -> x % 2 == 1 && y % 2 == 1 && (x + y) % 4 == 0;
            case 2 -> ((y == 3 || y == 7) && x % 5 != 1) || (y == 5 && (x == 3 || x == 9));
            default -> (x == 6 && y >= 2 && y <= 8 && y != 5) || (y == 5 && ((x >= 2 && x <= 4) || (x >= 8 && x <= 10)))
                    || (x % 4 == 1 && y % 4 == 1);
        };
    }

    /** A seat and the squares beside it stay empty: room to drop the first kernel and step out of its way. */
    private static boolean nearSeat(int x, int y) {
        for (int[] spot : SEAT_SPOTS) {
            if (Math.abs(spot[0] - x) + Math.abs(spot[1] - y) <= 1) return true;
        }
        return false;
    }
}
