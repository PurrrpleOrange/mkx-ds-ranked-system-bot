ALTER TABLE season_leaderboard_publications
    ADD COLUMN announcement_channel_id BIGINT,
    ADD COLUMN announcement_search_after_message_id BIGINT;
