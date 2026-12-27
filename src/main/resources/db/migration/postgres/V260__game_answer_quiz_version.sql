-- Two quizzes of one room may use the same question id, so an answer names the quiz its question came from.
-- NULL on rows written before this column: their room had one quiz, game_room.quiz_version_id.
ALTER TABLE game_answer ADD COLUMN quiz_version_id varchar(64);
