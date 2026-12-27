package com.erg.ergspringboot.lms.internal.game;

import com.erg.ergspringboot.lms.internal.game.GameModel.Conn;
import com.erg.ergspringboot.lms.internal.game.GameModel.Room;
import com.erg.ergspringboot.platform.realtime.RealtimeChannel;
import com.erg.ergspringboot.platform.realtime.RealtimeRejection;
import com.erg.ergspringboot.platform.realtime.RealtimeSink;
import com.erg.ergspringboot.platform.realtime.RealtimeSubscription;
import com.erg.ergspringboot.platform.security.MethodAuthorizationEvaluator;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Topic {@code game:<roomId>}: same tenant, and {@code lms.games.host} for the host and for a trial match, otherwise {@code lms.games.play}. */
@Component
class GameRealtimeChannel implements RealtimeChannel {

    static final String PREFIX = "game";

    private final GameRoomManager manager;
    private final MethodAuthorizationEvaluator permissions;

    GameRealtimeChannel(GameRoomManager manager, MethodAuthorizationEvaluator permissions) {
        this.manager = manager;
        this.permissions = permissions;
    }

    @Override
    public String prefix() {
        return PREFIX;
    }

    @Override
    public RealtimeSubscription subscribe(Caller caller, String roomId, JsonNode data, RealtimeSink sink) {
        Room room = manager.get(roomId);
        if (room == null || !room.tenantId.equals(caller.principal().tenantId())) {
            throw new RealtimeRejection("NOT_FOUND", "Room not found");
        }
        String userId = caller.principal().userId();
        boolean host = userId.equals(room.hostUserId);
        if (!permissions.isAllowedAny(caller.authentication(), host || room.practice ? "lms.games.host" : "lms.games.play", "*")) {
            throw new RealtimeRejection("FORBIDDEN", "Not allowed in this room");
        }
        Conn conn = manager.connect(sink, room, userId);
        return new RealtimeSubscription() {
            @Override
            public void onMessage(String type, JsonNode message) {
                manager.onMessage(room, conn, type, message);
            }

            @Override
            public void onClose() {
                manager.disconnect(room, conn);
            }
        };
    }
}
