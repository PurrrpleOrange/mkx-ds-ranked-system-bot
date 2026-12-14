CREATE TABLE season_leaderboard_messages (
    season_id BIGINT NOT NULL REFERENCES season_leaderboard_publications(season_id) ON DELETE CASCADE,
    part_index INTEGER NOT NULL CHECK (part_index >= 0),
    message_id BIGINT,
    search_after_message_id BIGINT,
    send_nonce VARCHAR(25),
    PRIMARY KEY (season_id, part_index)
);

INSERT INTO season_leaderboard_messages (season_id, part_index, message_id, search_after_message_id, send_nonce)
SELECT season_id, 0, message_id, search_after_message_id, send_nonce
FROM season_leaderboard_publications
WHERE message_id IS NOT NULL OR send_nonce IS NOT NULL;

UPDATE season_leaderboard_publications
SET requested_revision = requested_revision + 1
WHERE channel_id IS NOT NULL;

ALTER TABLE season_leaderboard_publications
    DROP COLUMN message_id,
    DROP COLUMN search_after_message_id,
    DROP COLUMN send_nonce;
