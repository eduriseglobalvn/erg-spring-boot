package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameEngine.GameException;
import com.erg.ergspringboot.lms.internal.game.GameModel.Player;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Reads the {@code town.*} messages of a player and passes them to {@link TownEngine}. */
final class TownMessages {

    private final TownEngine town;
    private final ObjectMapper mapper;

    TownMessages(TownEngine town, ObjectMapper mapper) {
        this.town = town;
        this.mapper = mapper;
    }

    /** Returns what only the sender is told (the result of an answer), else null. */
    Map<String, Object> handle(Room room, Player player, String type, JsonNode data, long now) {
        switch (type) {
            case "town.roll" -> town.roll(room, player, now);
            case "town.reroll" -> town.reroll(room, player, now);
            case "town.go" -> town.go(room, player, data.path("nudge").asInt(0), now);
            case "town.shield" -> town.shield(room, player);
            case "town.fly" -> town.fly(room, player, data.path("tile").asInt(-1), now);
            case "town.answer" -> {
                return town.answer(room, player, mapper.convertValue(data.path("answer"), Object.class), now);
            }
            case "town.bid" -> town.bid(room, player, data.path("amount").asInt(0), now);
            case "town.deal" -> town.deal(room, player, data.path("level").asInt(-1), now);
            case "town.card" -> town.card(room, player, data.path("card").asString(""), data.path("to").asString(""), now);
            case "town.bail" -> town.bail(room, player);
            case "town.sell" -> town.sell(room, player, data.path("tile").asInt(-1), now);
            case "town.offer" -> town.offer(room, player, data.path("to").asString(""), tiles(data.path("give")),
                    tiles(data.path("want")), data.path("cash").asInt(0), now);
            case "town.reply" -> town.reply(room, player, data.path("id").asLong(-1), data.path("yes").asBoolean(false), now);
            case "town.pet" -> town.pet(room, player, data.path("species").asString(""), data.path("stage").asInt(0));
            default -> throw new GameException("UNKNOWN_TYPE", "Unknown message type");
        }
        return null;
    }

    private static List<Integer> tiles(JsonNode list) {
        List<Integer> tiles = new ArrayList<>();
        list.forEach(tile -> tiles.add(tile.asInt(-1)));
        return tiles;
    }
}
