-- A room can mix the questions of several quizzes; game_room.quiz_version_id stays the first one.
-- No tenant_id, like game_player: reached only through game_room.
CREATE TABLE game_room_quiz (
    room_id         varchar(36) NOT NULL REFERENCES game_room (id) ON DELETE CASCADE,
    quiz_version_id varchar(64) NOT NULL,
    position        integer     NOT NULL,
    PRIMARY KEY (room_id, quiz_version_id)
);
CREATE INDEX idx_game_room_quiz_version ON game_room_quiz (quiz_version_id);

INSERT INTO game_room_quiz (room_id, quiz_version_id, position)
SELECT id, quiz_version_id, 0 FROM game_room;
