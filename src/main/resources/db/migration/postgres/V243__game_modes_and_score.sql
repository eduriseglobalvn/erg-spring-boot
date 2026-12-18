-- Modes with groups and one score for every game: a new game needs no table or column of its own.
ALTER TABLE game_room ADD COLUMN mode varchar(16) NOT NULL DEFAULT 'SOLO';
ALTER TABLE game_player ADD COLUMN score integer NOT NULL DEFAULT 0;
ALTER TABLE game_player ADD COLUMN team_no smallint;
UPDATE game_player SET score = stars + coins;
