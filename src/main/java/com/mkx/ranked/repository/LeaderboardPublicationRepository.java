package com.mkx.ranked.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class LeaderboardPublicationRepository {

    private final JdbcTemplate jdbc;

    public LeaderboardPublicationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void requestUpdate(long seasonId, Long announcementChannelId) {
        jdbc.update("""
                INSERT INTO season_leaderboard_publications (season_id, announcement_channel_id)
                VALUES (?, ?)
                ON CONFLICT (season_id) DO UPDATE
                SET requested_revision = season_leaderboard_publications.requested_revision + 1,
                    announcement_channel_id = COALESCE(EXCLUDED.announcement_channel_id,
                        season_leaderboard_publications.announcement_channel_id)
                """, seasonId, announcementChannelId);
    }

    public List<PendingPublication> findPending(boolean leaderboardEnabled) {
        return jdbc.query("""
                SELECT season_id, channel_id, requested_revision,
                       announcement_channel_id, announcement_search_after_message_id
                FROM season_leaderboard_publications
                WHERE requested_revision > published_revision
                  AND (? OR announcement_channel_id IS NOT NULL)
                ORDER BY season_id
                """, (row, index) -> new PendingPublication(
                row.getLong("season_id"),
                row.getObject("channel_id", Long.class),
                row.getLong("requested_revision"),
                row.getObject("announcement_channel_id", Long.class),
                row.getObject("announcement_search_after_message_id", Long.class)
        ), leaderboardEnabled);
    }

    public void beginAnnouncement(long seasonId, long searchAfterMessageId) {
        jdbc.update("""
                UPDATE season_leaderboard_publications
                SET announcement_search_after_message_id = ? WHERE season_id = ?
                """, searchAfterMessageId, seasonId);
    }

    public void markAnnounced(long seasonId) {
        jdbc.update("""
                UPDATE season_leaderboard_publications
                SET announcement_channel_id = NULL, announcement_search_after_message_id = NULL WHERE season_id = ?
                """, seasonId);
    }

    public List<PublicationPart> findParts(long seasonId) {
        return jdbc.query("""
                SELECT part_index, message_id, search_after_message_id, send_nonce
                FROM season_leaderboard_messages
                WHERE season_id = ?
                ORDER BY part_index
                """, (row, index) -> new PublicationPart(
                row.getInt("part_index"),
                row.getObject("message_id", Long.class),
                row.getLong("search_after_message_id"),
                row.getString("send_nonce")
        ), seasonId);
    }

    public void setChannel(long seasonId, long channelId) {
        jdbc.update("""
                UPDATE season_leaderboard_publications SET channel_id = ? WHERE season_id = ?
                """, channelId, seasonId);
    }

    public void beginSend(long seasonId, int partIndex, long searchAfterMessageId, String nonce) {
        jdbc.update("""
                INSERT INTO season_leaderboard_messages (season_id, part_index, search_after_message_id, send_nonce)
                VALUES (?, ?, ?, ?)
                """, seasonId, partIndex, searchAfterMessageId, nonce);
    }

    public void finishSend(long seasonId, int partIndex, long messageId) {
        jdbc.update("""
                UPDATE season_leaderboard_messages
                SET message_id = ?, search_after_message_id = NULL, send_nonce = NULL
                WHERE season_id = ? AND part_index = ?
                """, messageId, seasonId, partIndex);
    }

    public void removePart(long seasonId, int partIndex) {
        jdbc.update("""
                DELETE FROM season_leaderboard_messages WHERE season_id = ? AND part_index = ?
                """, seasonId, partIndex);
    }

    public void markPublished(PendingPublication publication) {
        jdbc.update("""
                UPDATE season_leaderboard_publications SET published_revision = ? WHERE season_id = ?
                """, publication.revision(), publication.seasonId());
    }

    public record PendingPublication(
            long seasonId,
            Long channelId,
            long revision,
            Long announcementChannelId,
            Long announcementSearchAfterMessageId
    ) {
    }

    public record PublicationPart(int index, Long messageId, long searchAfterMessageId, String sendNonce) {
    }
}
