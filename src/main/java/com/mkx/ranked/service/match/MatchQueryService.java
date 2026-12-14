package com.mkx.ranked.service.match;

import com.mkx.ranked.exception.MatchNotFoundException;
import com.mkx.ranked.exception.PlayerNotFoundException;
import com.mkx.ranked.exception.PlayerNotRegisteredException;
import com.mkx.ranked.model.dto.AdminMatchDto;
import com.mkx.ranked.model.dto.MatchHistoryEntryDto;
import com.mkx.ranked.model.dto.MatchReportPreviewDto;
import com.mkx.ranked.model.dto.PageDto;
import com.mkx.ranked.model.MatchEntity;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.MatchRepository;
import com.mkx.ranked.repository.PlayerRepository;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.service.season.SeasonQueryService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MatchQueryService {

    private final PlayerRepository playerRepository;
    private final SeasonPlayerRepository seasonPlayerRepository;
    private final MatchRepository matchRepository;
    private final SeasonQueryService seasonQueries;

    public MatchQueryService(PlayerRepository playerRepository,
                             SeasonPlayerRepository seasonPlayerRepository,
                             MatchRepository matchRepository,
                             SeasonQueryService seasonQueries) {
        this.playerRepository = playerRepository;
        this.seasonPlayerRepository = seasonPlayerRepository;
        this.matchRepository = matchRepository;
        this.seasonQueries = seasonQueries;
    }

    @Transactional(readOnly = true)
    public MatchReportPreviewDto prepareMatchReport(
            long reporterDiscordId,
            long opponentDiscordId,
            int reporterScore,
            int opponentScore
    ) {
        MatchValidator.validateReportedScore(reporterDiscordId, opponentDiscordId, reporterScore, opponentScore);

        PlayerEntity reporter = findPlayerByDiscordId(reporterDiscordId);
        PlayerEntity opponent = findPlayerByDiscordId(opponentDiscordId);
        SeasonEntity season = seasonQueries.getCurrentSeasonEntity();
        SeasonPlayerEntity reporterSeasonPlayer = findSeasonPlayer(season, reporter);
        SeasonPlayerEntity opponentSeasonPlayer = findSeasonPlayer(season, opponent);
        reporterSeasonPlayer.requireParticipationAllowed();
        opponentSeasonPlayer.requireParticipationAllowed();

        return new MatchReportPreviewDto(
                reporterDiscordId,
                opponentDiscordId,
                reporterSeasonPlayer.getDisplayName(),
                opponentSeasonPlayer.getDisplayName(),
                reporterScore,
                opponentScore
        );
    }

    @Transactional(readOnly = true)
    public AdminMatchDto getAdminMatchInfo(long matchId) {
        MatchEntity match = matchRepository.findById(matchId)
                .orElseThrow(() -> new MatchNotFoundException(matchId));
        SeasonPlayerEntity winner = match.getWinner();
        SeasonPlayerEntity loser = match.getLoser();

        return new AdminMatchDto(
                match.getId(),
                match.getSeason().getSeasonNumber(),
                winner.getDisplayName(),
                loser.getDisplayName(),
                winner.getPlayer().getDiscordId(),
                loser.getPlayer().getDiscordId(),
                match.getWinnerScore(),
                match.getLoserScore(),
                match.getDeltaWinner(),
                match.getDeltaLoser(),
                match.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<MatchHistoryEntryDto> getFullMatchHistory(long discordId) {
        PlayerEntity player = findPlayerByDiscordId(discordId);
        SeasonEntity season = seasonQueries.getCurrentSeasonEntity();
        SeasonPlayerEntity seasonPlayer = findSeasonPlayer(season, player);

        return matchRepository.findAllByWinnerOrLoserOrderByCreatedAtDesc(seasonPlayer, seasonPlayer)
                .stream()
                .map(match -> toHistoryEntry(match, seasonPlayer))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageDto<MatchHistoryEntryDto> getMatchHistory(
            long discordId,
            int page,
            int pageSize
    ) {
        PlayerEntity player = findPlayerByDiscordId(discordId);
        SeasonEntity season = seasonQueries.getCurrentSeasonEntity();
        SeasonPlayerEntity seasonPlayer = findSeasonPlayer(season, player);

        PageRequest pageRequest = PageRequest.of(Math.max(0, page), pageSize);

        Page<MatchEntity> matches = matchRepository.findBySeasonAndParticipant(
                season,
                seasonPlayer,
                pageRequest
        );

        List<MatchHistoryEntryDto> content = matches.stream()
                .map(match -> toHistoryEntry(match, seasonPlayer))
                .toList();

        return new PageDto<>(
                content,
                matches.getNumber(),
                matches.getTotalPages(),
                matches.getTotalElements(),
                matches.getSize()
        );
    }

    private MatchHistoryEntryDto toHistoryEntry(MatchEntity match, SeasonPlayerEntity currentPlayer) {
        boolean win = match.getWinner().getId().equals(currentPlayer.getId());
        SeasonPlayerEntity opponent = win ? match.getLoser() : match.getWinner();

        return new MatchHistoryEntryDto(
                match.getId(),
                win,
                opponent.getDisplayName(),
                win ? match.getWinnerScore() : match.getLoserScore(),
                win ? match.getLoserScore() : match.getWinnerScore(),
                win ? match.getDeltaWinner() : match.getDeltaLoser(),
                match.getCreatedAt()
        );
    }

    private PlayerEntity findPlayerByDiscordId(long discordId) {
        return playerRepository.findByDiscordId(discordId)
                .orElseThrow(() -> new PlayerNotFoundException(discordId));
    }

    private SeasonPlayerEntity findSeasonPlayer(SeasonEntity season, PlayerEntity player) {
        return seasonPlayerRepository.findBySeasonAndPlayer(season, player)
                .orElseThrow(() -> new PlayerNotRegisteredException(player.getDiscordId()));
    }
}
