package com.mkx.ranked.service.leaderboard;

import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.PageDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.RankTier;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.service.season.SeasonMapper;
import com.mkx.ranked.service.season.SeasonQueryService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.IntStream;

@Service
public class LeaderboardService {

    private final SeasonPlayerRepository seasonPlayerRepository;
    private final SeasonQueryService seasonQueries;

    public LeaderboardService(
            SeasonPlayerRepository seasonPlayerRepository,
            SeasonQueryService seasonQueries
    ) {
        this.seasonPlayerRepository = seasonPlayerRepository;
        this.seasonQueries = seasonQueries;
    }

    @Transactional(readOnly = true)
    public PageDto<LeaderboardEntryDto> getLeaderboardForActiveSeason(int page, int pageSize) {
        return getLeaderboardForSeason(seasonQueries.getActiveSeasonEntity(), page, pageSize);
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> getFullLeaderboardForActiveSeason() {
        return getLeaderboardForSeason(seasonQueries.getActiveSeasonEntity());
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntryDto> getLeaderboardForSeason(long seasonId) {
        SeasonEntity season = seasonQueries.getSeasonEntityById(seasonId);
        return getLeaderboardForSeason(season);
    }

    @Transactional(readOnly = true)
    public SeasonLeaderboard getSeasonLeaderboard(long seasonId) {
        SeasonEntity season = seasonQueries.getSeasonEntityById(seasonId);
        return new SeasonLeaderboard(SeasonMapper.toDto(season), getLeaderboardForSeason(season));
    }

    public record SeasonLeaderboard(SeasonDto season, List<LeaderboardEntryDto> entries) {
    }

    private PageDto<LeaderboardEntryDto> getLeaderboardForSeason(SeasonEntity season, int page, int pageSize) {
        PageRequest pageRequest = PageRequest.of(Math.max(0, page), pageSize);
        Page<SeasonPlayerEntity> standings = seasonPlayerRepository.findLeaderboardBySeason(season, pageRequest);

        int offset = standings.getNumber() * standings.getSize();
        List<LeaderboardEntryDto> content = IntStream.range(0, standings.getContent().size())
                .mapToObj(i -> toLeaderboardEntry(standings.getContent().get(i), offset + i))
                .toList();

        return new PageDto<>(
                content,
                standings.getNumber(),
                standings.getTotalPages(),
                standings.getTotalElements(),
                standings.getSize()
        );
    }

    private List<LeaderboardEntryDto> getLeaderboardForSeason(SeasonEntity season) {
        boolean finished = season.getStatus() == SeasonStatus.FINISHED;
        List<SeasonPlayerEntity> standings = finished
                ? seasonPlayerRepository.findFinalLeaderboardBySeason(season)
                : seasonPlayerRepository.findLeaderboardBySeason(season);
        return IntStream.range(0, standings.size())
                .mapToObj(i -> finished
                        ? toFinalLeaderboardEntry(standings.get(i))
                        : toLeaderboardEntry(standings.get(i), i))
                .toList();
    }

    private LeaderboardEntryDto toFinalLeaderboardEntry(SeasonPlayerEntity seasonPlayer) {
        if (seasonPlayer.getFinalRank() == null) {
            throw new BusinessException("Finished season contains a player without final rank.");
        }
        return toLeaderboardEntry(seasonPlayer, seasonPlayer.getFinalRank() - 1);
    }

    private LeaderboardEntryDto toLeaderboardEntry(SeasonPlayerEntity seasonPlayer, int zeroBasedRank) {
        int rank = zeroBasedRank + 1;
        RankTier tier = RankTier.getTierByRank(rank);
        PlayerEntity player = seasonPlayer.getPlayer();

        return new LeaderboardEntryDto(
                rank,
                player.getId(),
                player.getDiscordId(),
                player.getUsername(),
                seasonPlayer.getDisplayName(),
                seasonPlayer.getRating(),
                seasonPlayer.getGamesPlayed(),
                tier.getName(),
                tier.getEmoji()
        );
    }
}
