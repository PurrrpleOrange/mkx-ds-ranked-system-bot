package com.mkx.ranked.service.match;

import com.mkx.ranked.exception.MatchNotFoundException;
import com.mkx.ranked.model.dto.AdminMatchDto;
import com.mkx.ranked.model.dto.MatchHistoryEntryDto;
import com.mkx.ranked.model.MatchEntity;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.MatchRepository;
import com.mkx.ranked.repository.PlayerRepository;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.service.season.SeasonQueryService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MatchQueryServiceTest {

    @Test
    void adminMatchInfoMapsLazyGraphInsideMatchQueryService() {
        PlayerRepository playerRepository = mock(PlayerRepository.class);
        SeasonPlayerRepository seasonPlayerRepository = mock(SeasonPlayerRepository.class);
        MatchRepository matchRepository = mock(MatchRepository.class);
        SeasonQueryService seasonService = mock(SeasonQueryService.class);
        MatchQueryService service = new MatchQueryService(
                playerRepository,
                seasonPlayerRepository,
                matchRepository,
                seasonService
        );

        PlayerEntity winnerPlayer = player(1L, 11L, "Winner Discord");
        PlayerEntity loserPlayer = player(2L, 22L, "Loser Discord");
        SeasonEntity season = mock(SeasonEntity.class);
        SeasonPlayerEntity winner = mock(SeasonPlayerEntity.class);
        SeasonPlayerEntity loser = mock(SeasonPlayerEntity.class);
        MatchEntity match = mock(MatchEntity.class);
        LocalDateTime createdAt = LocalDateTime.of(2026, 8, 31, 20, 30);

        when(season.getSeasonNumber()).thenReturn(9);
        when(winner.getDisplayName()).thenReturn("Sub-Zero");
        when(winner.getPlayer()).thenReturn(winnerPlayer);
        when(loser.getDisplayName()).thenReturn("Scorpion");
        when(loser.getPlayer()).thenReturn(loserPlayer);
        when(match.getId()).thenReturn(501L);
        when(match.getSeason()).thenReturn(season);
        when(match.getWinner()).thenReturn(winner);
        when(match.getLoser()).thenReturn(loser);
        when(match.getWinnerScore()).thenReturn(5);
        when(match.getLoserScore()).thenReturn(3);
        when(match.getDeltaWinner()).thenReturn(21);
        when(match.getDeltaLoser()).thenReturn(-21);
        when(match.getCreatedAt()).thenReturn(createdAt);
        when(matchRepository.findById(501L)).thenReturn(Optional.of(match));

        AdminMatchDto result = service.getAdminMatchInfo(501L);

        assertEquals(501L, result.matchId());
        assertEquals(9, result.seasonNumber());
        assertEquals("Sub-Zero", result.winnerDisplayName());
        assertEquals("Scorpion", result.loserDisplayName());
        assertEquals(11L, result.winnerDiscordId());
        assertEquals(22L, result.loserDiscordId());
        assertEquals(5, result.winnerScore());
        assertEquals(3, result.loserScore());
        assertEquals(21, result.deltaWinner());
        assertEquals(-21, result.deltaLoser());
        assertEquals(createdAt, result.createdAt());
    }

    @Test
    void fullMatchHistoryContainsMatchIdsInRepositoryOrder() {
        PlayerRepository playerRepository = mock(PlayerRepository.class);
        SeasonPlayerRepository seasonPlayerRepository = mock(SeasonPlayerRepository.class);
        MatchRepository matchRepository = mock(MatchRepository.class);
        SeasonQueryService seasonService = mock(SeasonQueryService.class);
        MatchQueryService service = new MatchQueryService(
                playerRepository,
                seasonPlayerRepository,
                matchRepository,
                seasonService
        );

        PlayerEntity player = player(1L, 11L, "Discord Player");
        SeasonEntity season = mock(SeasonEntity.class);
        SeasonPlayerEntity participant = mock(SeasonPlayerEntity.class);
        SeasonPlayerEntity opponent = mock(SeasonPlayerEntity.class);
        MatchEntity newest = historyMatch(502L, season, participant, opponent, 5, 2, 18);
        MatchEntity older = historyMatch(501L, season, opponent, participant, 5, 4, 20);

        when(playerRepository.findByDiscordId(11L)).thenReturn(Optional.of(player));
        when(seasonService.getCurrentSeasonEntity()).thenReturn(season);
        when(seasonPlayerRepository.findBySeasonAndPlayer(season, player)).thenReturn(Optional.of(participant));
        when(matchRepository.findAllByWinnerOrLoserOrderByCreatedAtDesc(participant, participant))
                .thenReturn(List.of(newest, older));
        when(participant.getId()).thenReturn(101L);
        when(opponent.getId()).thenReturn(102L);
        when(opponent.getDisplayName()).thenReturn("Opponent");

        List<MatchHistoryEntryDto> result = service.getFullMatchHistory(11L);

        assertEquals(List.of(502L, 501L), result.stream().map(MatchHistoryEntryDto::matchId).toList());
        assertTrue(result.get(0).win());
        assertFalse(result.get(1).win());
        assertEquals("Opponent", result.get(0).opponentDisplayName());
        assertEquals("Opponent", result.get(1).opponentDisplayName());
    }

    @Test
    void adminMatchLookupRejectsUnknownMatch() {
        MatchRepository matchRepository = mock(MatchRepository.class);
        MatchQueryService service = new MatchQueryService(mock(PlayerRepository.class),
                mock(SeasonPlayerRepository.class), matchRepository, mock(SeasonQueryService.class));
        when(matchRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(MatchNotFoundException.class, () -> service.getAdminMatchInfo(999L));
    }

    private MatchEntity historyMatch(
            long id,
            SeasonEntity season,
            SeasonPlayerEntity winner,
            SeasonPlayerEntity loser,
            int winnerScore,
            int loserScore,
            int deltaWinner
    ) {
        MatchEntity match = mock(MatchEntity.class);
        when(match.getId()).thenReturn(id);
        when(match.getSeason()).thenReturn(season);
        when(match.getWinner()).thenReturn(winner);
        when(match.getLoser()).thenReturn(loser);
        when(match.getWinnerScore()).thenReturn(winnerScore);
        when(match.getLoserScore()).thenReturn(loserScore);
        when(match.getDeltaWinner()).thenReturn(deltaWinner);
        when(match.getDeltaLoser()).thenReturn(-deltaWinner);
        when(match.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 9, 1, 10, 0));
        return match;
    }

    private PlayerEntity player(long id, long discordId, String displayName) {
        PlayerEntity player = mock(PlayerEntity.class);
        when(player.getId()).thenReturn(id);
        when(player.getDiscordId()).thenReturn(discordId);
        when(player.getUsername()).thenReturn(displayName);
        return player;
    }
}
