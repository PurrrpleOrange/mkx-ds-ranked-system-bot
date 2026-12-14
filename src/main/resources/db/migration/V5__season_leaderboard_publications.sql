CREATE TABLE season_leaderboard_publications (
    season_id BIGINT PRIMARY KEY REFERENCES seasons(id) ON DELETE CASCADE,
    channel_id BIGINT,
    message_id BIGINT,
    search_after_message_id BIGINT,
    send_nonce VARCHAR(25),
    requested_revision BIGINT NOT NULL DEFAULT 1,
    published_revision BIGINT NOT NULL DEFAULT 0
);

INSERT INTO season_leaderboard_publications (season_id)
SELECT id FROM seasons WHERE status = 'ACTIVE';
