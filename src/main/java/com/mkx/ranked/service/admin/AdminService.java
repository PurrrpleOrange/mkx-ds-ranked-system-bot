package com.mkx.ranked.service.admin;

import com.mkx.ranked.model.dto.AdminMatchDto;
import com.mkx.ranked.model.dto.AdminPlayerDto;
import com.mkx.ranked.model.dto.AdminRegisteredPlayerDto;
import com.mkx.ranked.model.dto.AdminSeasonStatisticsDto;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.PlayerProfileDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.service.leaderboard.LeaderboardService;
import com.mkx.ranked.service.match.MatchQueryService;
import com.mkx.ranked.service.match.MatchService;
import com.mkx.ranked.service.player.PlayerService;
import com.mkx.ranked.service.season.SeasonHistoryService;
import com.mkx.ranked.service.season.SeasonQueryService;
import com.mkx.ranked.service.season.SeasonService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class AdminService {

    private final SeasonService seasonService;
    private final SeasonQueryService seasonQueries;
    private final MatchService matchService;
    private final MatchQueryService matchQueries;
    private final PlayerService playerService;
    private final LeaderboardService leaderboardService;
    private final SeasonHistoryService seasonHistoryService;

    public AdminService(
            SeasonService seasonService,
            SeasonQueryService seasonQueries,
            MatchService matchService,
            MatchQueryService matchQueries,
            PlayerService playerService,
            LeaderboardService leaderboardService,
            SeasonHistoryService seasonHistoryService
    ) {
        this.seasonService = seasonService;
        this.seasonQueries = seasonQueries;
        this.matchService = matchService;
        this.matchQueries = matchQueries;
        this.playerService = playerService;
        this.leaderboardService = leaderboardService;
        this.seasonHistoryService = seasonHistoryService;
    }

    public SeasonDto createSeason(int seasonNumber, String name, LocalDateTime plannedEndDate) {
        return seasonService.createNewSeason(seasonNumber, name, plannedEndDate);
    }

    public SeasonDto activateSeason(int seasonNumber, long announcementChannelId) {
        return seasonService.activateSeasonByNumber(seasonNumber, announcementChannelId);
    }

    public SeasonDto finishActiveSeason() {
        return seasonService.finishActiveSeason();
    }

    public SeasonDto getSeasonInfo(Integer seasonNumber) {
        return seasonNumber == null
                ? seasonQueries.getActiveSeason()
                : seasonQueries.getSeasonByNumber(seasonNumber);
    }

    public SeasonDto getSeasonInfoById(long seasonId) {
        return seasonQueries.getSeasonById(seasonId);
    }

    public List<SeasonDto> getAllSeasons() {
        return seasonQueries.getAllSeasons();
    }

    public SeasonDto updateActiveSeasonPlannedEndDate(LocalDateTime plannedEndDate) {
        return seasonService.updatePlannedEndDate(plannedEndDate);
    }

    public SeasonDto updateActiveSeasonInfo(
            int seasonNumber,
            String name,
            LocalDateTime plannedEndDate
    ) {
        return seasonService.updateActiveSeasonInfo(seasonNumber, name, plannedEndDate);
    }

    public AdminSeasonStatisticsDto getPreviousSeasonStatisticsById(long seasonId) {
        return seasonHistoryService.getFinishedSeasonStatistics(seasonId);
    }

    public AdminSeasonStatisticsDto getPreviousSeasonStatisticsByNumber(int seasonNumber) {
        return seasonHistoryService.getFinishedSeasonStatisticsByNumber(seasonNumber);
    }

    public AdminMatchDto getMatchInfo(long matchId) {
        return matchQueries.getAdminMatchInfo(matchId);
    }

    public void deleteMatch(long matchId) {
        matchService.revertMatch(matchId);
    }

    public AdminPlayerDto getPlayerInfo(long discordId) {
        return playerService.getAdminPlayerInfo(discordId);
    }

    public PlayerProfileDto getPlayerRemovalPreview(long discordId) {
        return playerService.getProfile(discordId);
    }

    public void removePlayerFromSeason(long seasonId, long discordId, long administratorDiscordId) {
        playerService.removeFromSeason(seasonId, discordId, administratorDiscordId);
    }

    public PlayerProfileDto getPlayerRestorationPreview(long discordId) {
        return playerService.getProfile(discordId);
    }

    public void restorePlayerToSeason(long seasonId, long discordId) {
        playerService.restoreToSeason(seasonId, discordId);
    }

    public List<AdminRegisteredPlayerDto> getAllRegisteredPlayers() {
        return playerService.getAllRegisteredPlayersForActiveSeason();
    }

    public List<LeaderboardEntryDto> getActiveSeasonLeaderboard() {
        return leaderboardService.getFullLeaderboardForActiveSeason();
    }
}
