package com.mkx.ranked.service.match;

import com.mkx.ranked.exception.InvalidMatchException;
import com.mkx.ranked.model.MatchEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;

final class MatchValidator {

    private MatchValidator() {
    }

    static void validateReportedScore(
            long reporterDiscordId,
            long opponentDiscordId,
            int reporterScore,
            int opponentScore
    ) {
        validateDiscordId(reporterDiscordId);
        validateDiscordId(opponentDiscordId);

        if (reporterDiscordId == opponentDiscordId) {
            throw new InvalidMatchException("You cannot report a match against yourself.");
        }

        if (!((reporterScore == 5 && opponentScore >= 0 && opponentScore < 5)
                || (opponentScore == 5 && reporterScore >= 0 && reporterScore < 5))) {
            throw new InvalidMatchException("Invalid FT5 score. Exactly one player must have 5 wins.");
        }
    }

    static void validateWinnerScore(
            long winnerDiscordId,
            long loserDiscordId,
            int winnerScore,
            int loserScore
    ) {
        validateDiscordId(winnerDiscordId);
        validateDiscordId(loserDiscordId);

        if (winnerDiscordId == loserDiscordId) {
            throw new InvalidMatchException("You cannot play a ranked match against yourself.");
        }

        if (winnerScore != 5 || loserScore < 0 || loserScore > 4 || winnerScore <= loserScore) {
            throw new InvalidMatchException("Invalid FT5 score. Winner must have 5 wins and loser must have 0-4 wins.");
        }
    }

    static void validateSameSeason(
            SeasonEntity season,
            SeasonPlayerEntity winner,
            SeasonPlayerEntity loser
    ) {
        if (winner.getId().equals(loser.getId())) {
            throw new InvalidMatchException("Winner and loser must be different players.");
        }

        Long seasonId = season.getId();
        if (!seasonId.equals(winner.getSeason().getId()) || !seasonId.equals(loser.getSeason().getId())) {
            throw new InvalidMatchException("Match participants must belong to the active season.");
        }
    }

    static void validateRollbackState(
            MatchEntity match,
            SeasonPlayerEntity winner,
            SeasonPlayerEntity loser
    ) {
        validateSameSeason(match.getSeason(), winner, loser);

        if (winner.getGamesPlayed() <= 0 || loser.getGamesPlayed() <= 0) {
            throw new InvalidMatchException("Cannot rollback match because participant gamesPlayed would become negative.");
        }

        int restoredWinnerRating = winner.getRating() - match.getDeltaWinner();
        int restoredLoserRating = loser.getRating() - match.getDeltaLoser();
        if (restoredWinnerRating < 0 || restoredLoserRating < 0) {
            throw new InvalidMatchException("Cannot rollback match because participant rating would become negative.");
        }
    }

    private static void validateDiscordId(long discordId) {
        if (discordId <= 0) {
            throw new InvalidMatchException("Discord ID must be positive.");
        }
    }
}
