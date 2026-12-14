package com.mkx.ranked.service.match;

import com.mkx.ranked.exception.InvalidMatchException;
import com.mkx.ranked.exception.MatchNotFoundException;
import com.mkx.ranked.exception.PlayerNotFoundException;
import com.mkx.ranked.exception.PlayerNotRegisteredException;
import com.mkx.ranked.model.dto.MatchResult;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.model.MatchEntity;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.MatchRepository;
import com.mkx.ranked.repository.PlayerRepository;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.service.leaderboard.LeaderboardUpdateRequests;
import com.mkx.ranked.service.season.SeasonQueryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);

    private final PlayerRepository playerRepository;
    private final SeasonPlayerRepository seasonPlayerRepository;
    private final MatchRepository matchRepository;
    private final SeasonQueryService seasonQueries;
    private final LeaderboardUpdateRequests leaderboardUpdates;

    public MatchService(
            PlayerRepository playerRepository,
            SeasonPlayerRepository seasonPlayerRepository,
            MatchRepository matchRepository,
            SeasonQueryService seasonQueries,
            LeaderboardUpdateRequests leaderboardUpdates
    ) {
        this.playerRepository = playerRepository;
        this.seasonPlayerRepository = seasonPlayerRepository;
        this.matchRepository = matchRepository;
        this.seasonQueries = seasonQueries;
        this.leaderboardUpdates = leaderboardUpdates;
    }

    @Transactional
    public MatchResult confirmReportedMatch(
            long reporterDiscordId,
            long opponentDiscordId,
            int reporterScore,
            int opponentScore
    ) {
        MatchValidator.validateReportedScore(reporterDiscordId, opponentDiscordId, reporterScore, opponentScore);

        if (reporterScore == 5) {
            return processMatchResult(reporterDiscordId, opponentDiscordId, reporterScore, opponentScore);
        }

        return processMatchResult(opponentDiscordId, reporterDiscordId, opponentScore, reporterScore);
    }

    @Transactional
    public MatchResult processMatchResult(
            long winnerDiscordId,
            long loserDiscordId,
            int winnerScore,
            int loserScore
    ) {
        MatchValidator.validateWinnerScore(winnerDiscordId, loserDiscordId, winnerScore, loserScore);

        PlayerEntity winnerPlayer = findPlayerByDiscordId(winnerDiscordId);
        PlayerEntity loserPlayer = findPlayerByDiscordId(loserDiscordId);
        SeasonEntity season = seasonQueries.getActiveSeasonEntityForReadLock();
        LockedParticipants participants = findSeasonPlayersForUpdate(season, winnerPlayer, loserPlayer);
        SeasonPlayerEntity winner = participants.winner();
        SeasonPlayerEntity loser = participants.loser();
        winner.requireParticipationAllowed();
        loser.requireParticipationAllowed();

        MatchValidator.validateSameSeason(season, winner, loser);

        EloCalculator.RatingChange ratingChange = EloCalculator.calculate(
                winner.getRating(),
                winner.getGamesPlayed(),
                loser.getRating(),
                loser.getGamesPlayed(),
                winnerScore,
                loserScore
        );

        int deltaWinner = calculateAppliedDelta(winner.getRating(), ratingChange.deltaWinner());
        int deltaLoser = calculateAppliedDelta(loser.getRating(), ratingChange.deltaLoser());

        winner.setRating(winner.getRating() + deltaWinner);
        winner.setGamesPlayed(winner.getGamesPlayed() + 1);
        loser.setRating(Math.max(0, loser.getRating() + deltaLoser));
        loser.setGamesPlayed(loser.getGamesPlayed() + 1);

        MatchEntity match = new MatchEntity(
                season,
                winner,
                loser,
                winnerScore,
                loserScore,
                deltaWinner,
                deltaLoser
        );

        seasonPlayerRepository.save(winner);
        seasonPlayerRepository.save(loser);
        MatchEntity saved = matchRepository.save(match);
        leaderboardUpdates.request(season.getId());

        log.info("MATCH SUCCESS [#{}]: {} {}:{} {}", saved.getId(),
                winner.getDisplayName(), winnerScore, loserScore, loser.getDisplayName());

        return new MatchResult(
                saved.getId(),
                winnerPlayer.getDiscordId(),
                winner.getDisplayName(),
                loserPlayer.getDiscordId(),
                loser.getDisplayName(),
                winnerScore,
                loserScore,
                deltaWinner,
                deltaLoser,
                winner.getRating(),
                loser.getRating()
        );
    }

    @Transactional
    public void revertMatch(Long matchId) {
        MatchEntity match = matchRepository.findByIdForUpdate(matchId)
                .orElseThrow(() -> new MatchNotFoundException(matchId));

        if (match.getSeason().getStatus() == SeasonStatus.FINISHED) {
            throw new InvalidMatchException("Cannot revert a match from a FINISHED season.");
        }

        SeasonEntity activeSeason = seasonQueries.getActiveSeasonEntityForReadLock();
        if (!activeSeason.getId().equals(match.getSeason().getId())) {
            throw new InvalidMatchException("Only matches from the ACTIVE season can be reverted.");
        }

        LockedParticipants participants = findSeasonPlayersForUpdate(match.getWinner().getId(), match.getLoser().getId());
        SeasonPlayerEntity winner = participants.winner();
        SeasonPlayerEntity loser = participants.loser();

        MatchValidator.validateRollbackState(match, winner, loser);

        winner.setRating(winner.getRating() - match.getDeltaWinner());
        winner.setGamesPlayed(winner.getGamesPlayed() - 1);
        loser.setRating(loser.getRating() - match.getDeltaLoser());
        loser.setGamesPlayed(loser.getGamesPlayed() - 1);

        seasonPlayerRepository.save(winner);
        seasonPlayerRepository.save(loser);
        matchRepository.delete(match);
        leaderboardUpdates.request(activeSeason.getId());

        log.info("ADMIN ACTION SUCCESS: reverted match #{}", matchId);
    }

    private PlayerEntity findPlayerByDiscordId(long discordId) {
        return playerRepository.findByDiscordId(discordId)
                .orElseThrow(() -> new PlayerNotFoundException(discordId));
    }

    private LockedParticipants findSeasonPlayersForUpdate(
            SeasonEntity season,
            PlayerEntity winnerPlayer,
            PlayerEntity loserPlayer
    ) {
        List<SeasonPlayerEntity> locked = seasonPlayerRepository.findAllBySeasonAndPlayerInForUpdate(
                season,
                List.of(winnerPlayer, loserPlayer)
        );

        Map<Long, SeasonPlayerEntity> byPlayerId = new HashMap<>();
        for (SeasonPlayerEntity seasonPlayer : locked) {
            byPlayerId.put(seasonPlayer.getPlayer().getId(), seasonPlayer);
        }

        if (!byPlayerId.containsKey(winnerPlayer.getId())) {
            throw new PlayerNotRegisteredException(winnerPlayer.getDiscordId());
        }
        if (!byPlayerId.containsKey(loserPlayer.getId())) {
            throw new PlayerNotRegisteredException(loserPlayer.getDiscordId());
        }

        return new LockedParticipants(byPlayerId.get(winnerPlayer.getId()), byPlayerId.get(loserPlayer.getId()));
    }

    private LockedParticipants findSeasonPlayersForUpdate(Long winnerSeasonPlayerId, Long loserSeasonPlayerId) {
        List<SeasonPlayerEntity> locked = seasonPlayerRepository.findAllByIdInForUpdate(
                List.of(winnerSeasonPlayerId, loserSeasonPlayerId)
        );

        Map<Long, SeasonPlayerEntity> bySeasonPlayerId = new HashMap<>();
        for (SeasonPlayerEntity seasonPlayer : locked) {
            bySeasonPlayerId.put(seasonPlayer.getId(), seasonPlayer);
        }

        if (!bySeasonPlayerId.containsKey(winnerSeasonPlayerId) || !bySeasonPlayerId.containsKey(loserSeasonPlayerId)) {
            throw new InvalidMatchException("Cannot rollback match because participant state was not found.");
        }

        return new LockedParticipants(bySeasonPlayerId.get(winnerSeasonPlayerId), bySeasonPlayerId.get(loserSeasonPlayerId));
    }

    private int calculateAppliedDelta(int currentRating, int rawDelta) {
        return Math.max(0, currentRating + rawDelta) - currentRating;
    }

    private record LockedParticipants(SeasonPlayerEntity winner, SeasonPlayerEntity loser) {
    }
}
