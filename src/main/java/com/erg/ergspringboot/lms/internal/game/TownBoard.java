package com.erg.ergspringboot.lms.internal.game;

import java.util.List;

/**
 * The board of the TOWN game (Phố Tri Thức) as the rules see it: what each of the 40 squares is and what it costs.
 * Names and pictures live in the frontend ({@code town/engine/town-board.ts}), square by square in the same order.
 */
final class TownBoard {

    private TownBoard() { }

    /** RECESS sends the player to DETENTION, like the jail of the classic game; who only walks onto it is a visitor. */
    enum Kind { GATE, DETENTION, EXPRESS, RECESS, PLOT, BUS, BOX, FEE, STAGE }

    /** Where a detained player waits; the squares 6 to 8 after it are landed on most. */
    static final int DETENTION = 10;

    /** {@code group} from 1 for plots, 0 otherwise; {@code price} is the fee on a fee square. */
    record Tile(Kind kind, int group, int price) { }

    /** A mystery-box card: money for the player, money from (or to, when negative) each other player, energy. */
    record Card(int cash, int fromEach, int energy, boolean toGate) { }

    static final int SIZE = 40;
    static final int EXPRESS = 20;
    static final int BUS_PRICE = 150;

    private static Tile plot(int group, int price) {
        return new Tile(Kind.PLOT, group, price);
    }

    private static Tile of(Kind kind) {
        return new Tile(kind, 0, kind == Kind.BUS ? BUS_PRICE : 0);
    }

    /** Ten squares a side: a corner, then two groups of three plots, a bus stop in the middle, and two other squares. */
    static final List<Tile> TILES = List.of(
            of(Kind.GATE), plot(1, 100), of(Kind.BOX), plot(1, 100), of(Kind.BUS), plot(1, 120), new Tile(Kind.FEE, 0, 80), plot(2, 140),
            plot(2, 140), plot(2, 160),
            of(Kind.DETENTION), plot(3, 180), plot(3, 180), of(Kind.BOX), of(Kind.BUS), plot(3, 200), plot(4, 220), plot(4, 220),
            new Tile(Kind.FEE, 0, 90), plot(4, 240),
            of(Kind.EXPRESS), plot(5, 260), of(Kind.STAGE), plot(5, 260), of(Kind.BUS), plot(5, 280), plot(6, 300), of(Kind.BOX),
            plot(6, 300), plot(6, 320),
            of(Kind.RECESS), plot(7, 340), plot(7, 340), of(Kind.BOX), of(Kind.BUS), plot(7, 360), plot(8, 380), new Tile(Kind.FEE, 0, 100),
            plot(8, 380), plot(8, 420));

    /** In the order the frontend words them. */
    static final List<Card> CARDS = List.of(
            new Card(100, 0, 0, false), new Card(60, 0, 0, false), new Card(-60, 0, 0, false), new Card(0, 0, 2, false),
            new Card(0, 0, 0, true), new Card(0, 30, 0, false), new Card(0, -20, 0, false), new Card(-40, 0, 1, false));

    /**
     * Cards kept in hand until their owner plays them, worded by the frontend after {@link #CARDS}. SUMMON sends a player
     * to detention, PARDON keeps its owner out of it by itself, COLLECT takes a player's rents of this round, SWAP
     * trades places.
     */
    static final List<String> HAND_CARDS = List.of("SUMMON", "PARDON", "COLLECT", "SWAP");

    static Tile tile(int index) {
        return TILES.get(index);
    }
}
