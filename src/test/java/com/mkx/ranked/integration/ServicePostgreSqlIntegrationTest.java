package com.mkx.ranked.integration;

import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.exception.InvalidMatchException;
import com.mkx.ranked.exception.MatchNotFoundException;
import com.mkx.ranked.exception.PlayerRemovedFromSeasonException;
import com.mkx.ranked.exception.SeasonNotActiveException;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.MatchResult;
import com.mkx.ranked.model.dto.PageDto;
import com.mkx.ranked.model.dto.RegistrationResultDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.dto.SeasonPlayerHistoryDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.model.MatchEntity;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.LeaderboardPublicationRepository;
import com.mkx.ranked.repository.MatchRepository;
import com.mkx.ranked.repository.PlayerRepository;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.repository.SeasonRepository;
import com.mkx.ranked.service.leaderboard.LeaderboardService;
import com.mkx.ranked.service.match.MatchQueryService;
import com.mkx.ranked.service.match.MatchService;
import com.mkx.ranked.service.player.PlayerService;
import com.mkx.ranked.service.player.RegistrationService;
import com.mkx.ranked.service.season.SeasonHistoryService;
import com.mkx.ranked.service.season.SeasonService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServicePostgreSqlIntegrationTest extends PostgreSqlIntegrationTestSupport {

    @Autowired
    SeasonService seasonService;

    @Autowired
    RegistrationService registrationService;

    @Autowired
    MatchService matchService;

    @Autowired
    MatchQueryService matchQueries;

    @Autowired
    LeaderboardService leaderboardService;

    @Autowired
    SeasonHistoryService seasonHistoryService;

    @Autowired
    SeasonRepository seasonRepository;

    @Autowired
    PlayerRepository playerRepository;

    @Autowired
    SeasonPlayerRepository seasonPlayerRepository;

    @Autowired
    MatchRepository matchRepository;

    @Autowired
    PlayerService playerService;

    @Autowired
    LeaderboardPublicationRepository publications;

    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void activationPersistsTheAnnouncementUntilItHasBeenSent() {
        SeasonDto draft = seasonService.createNewSeason("First", null);
        assertTrue(publications.findPending(false).isEmpty());

        SeasonDto active = seasonService.activateSeasonByNumber(draft.seasonNumber(), 789L);
        var toAnnounce = publications.findPending(false).get(0);
        assertEquals(active.id(), toAnnounce.seasonId());
        assertEquals(789L, toAnnounce.announcementChannelId());

        publications.beginAnnouncement(active.id(), 456L);
        seasonService.updateActiveSeasonInfo(draft.seasonNumber(), "Renamed", null);
        var revised = publications.findPending(false).get(0);
        assertEquals(789L, revised.announcementChannelId());
        assertEquals(456L, revised.announcementSearchAfterMessageId());
        assertEquals(toAnnounce.revision() + 1, revised.revision());

        publications.markAnnounced(active.id());
        assertTrue(publications.findPending(false).isEmpty());
        assertNull(publications.findPending(true).get(0).announcementChannelId());
    }

    @Test
    void publicationTracksOnlyCommittedSeasonAndMatchChanges() {
        SeasonDto draft = seasonService.createNewSeason("First", null);
        assertTrue(publications.findPending(true).isEmpty());

        SeasonDto season = seasonService.activateSeason(draft.id());
        var initial = publications.findPending(true).get(0);
        assertEquals(season.id(), initial.seasonId());
        publications.setChannel(season.id(), 123L);
        publications.beginSend(season.id(), 0, 0L, "nonce");
        publications.finishSend(season.id(), 0, 456L);
        publications.markPublished(initial);
        register(11L, "First");
        register(22L, "Second");
        assertTrue(publications.findPending(true).isEmpty());

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            matchService.confirmReportedMatch(11L, 22L, 5, 2);
            status.setRollbackOnly();
        });
        assertTrue(publications.findPending(true).isEmpty());
        assertTrue(leaderboardService.getSeasonLeaderboard(season.id()).entries().isEmpty());

        MatchResult match = matchService.confirmReportedMatch(11L, 22L, 5, 2);
        var afterMatch = publications.findPending(true).get(0);
        assertEquals(456L, publications.findParts(season.id()).get(0).messageId());
        assertEquals(2, leaderboardService.getSeasonLeaderboard(season.id()).entries().size());

        matchService.revertMatch(match.matchId());
        publications.markPublished(afterMatch);
        var afterRevert = publications.findPending(true).get(0);
        assertEquals(afterMatch.revision() + 1, afterRevert.revision());
        assertEquals(456L, publications.findParts(season.id()).get(0).messageId());
        assertTrue(leaderboardService.getSeasonLeaderboard(season.id()).entries().isEmpty());

        seasonService.finishActiveSeason();
        var finished = publications.findPending(true).get(0);
        assertEquals(456L, publications.findParts(season.id()).get(0).messageId());
        assertEquals(SeasonStatus.FINISHED, leaderboardService.getSeasonLeaderboard(season.id()).season().status());
        publications.markPublished(finished);

        SeasonDto next = createAndActivateSeason("Second");
        var nextPublication = publications.findPending(true).get(0);
        assertEquals(1, publications.findPending(true).size());
        assertEquals(next.id(), nextPublication.seasonId());
        assertTrue(publications.findParts(next.id()).isEmpty());
    }

    @Test
    void restoredPlayerReturnsToLeaderboardWithSavedProgressAndCanPlayAgain() {
        SeasonDto season = createAndActivateSeason("Restoration");
        register(11L, "Restored");
        register(22L, "Opponent");
        matchService.processMatchResult(11L, 22L, 5, 2);
        var standings = leaderboardService.getFullLeaderboardForActiveSeason();
        var ownHistory = matchQueries.getFullMatchHistory(11L);
        var opponentHistory = matchQueries.getFullMatchHistory(22L);
        var profile = playerService.getProfile(11L);
        var opponentProfile = playerService.getProfile(22L);
        playerService.removeFromSeason(season.id(), 11L, 999L);

        playerService.restoreToSeason(season.id(), 11L);

        assertEquals(profile, playerService.getProfile(11L));
        assertEquals(opponentProfile, playerService.getProfile(22L));
        assertEquals(standings, leaderboardService.getFullLeaderboardForActiveSeason());
        assertEquals(ownHistory, matchQueries.getFullMatchHistory(11L));
        assertEquals(opponentHistory, matchQueries.getFullMatchHistory(22L));
        assertEquals(2, playerService.getAllRegisteredPlayersForActiveSeason().size());
        assertEquals(1, matchRepository.count());
        assertThrows(BusinessException.class, () -> playerService.restoreToSeason(season.id(), 11L));
        registrationService.updateCurrentSeasonDisplayName(11L, "Back again");
        matchQueries.prepareMatchReport(22L, 11L, 5, 3);
        matchService.confirmReportedMatch(22L, 11L, 5, 3);
        assertEquals(2, matchRepository.count());
        assertEquals(2, playerService.getProfile(11L).gamesPlayed());
        seasonService.finishActiveSeason();
        assertNotNull(participation(season.id(), 11L).getFinalRank());
    }

    @Test
    void removalPreservesMatchesAndOpponentsProgressWhileAllowingStatisticsAndNextSeason() {
        SeasonDto season = createAndActivateSeason("Removal");
        register(11L, "Removed");
        register(22L, "Opponent one");
        register(33L, "Opponent two");
        MatchResult win = matchService.processMatchResult(11L, 22L, 5, 2);
        matchService.processMatchResult(33L, 11L, 5, 3);
        var ownHistory = matchQueries.getFullMatchHistory(11L);
        var firstHistory = matchQueries.getFullMatchHistory(22L);
        var secondHistory = matchQueries.getFullMatchHistory(33L);
        int firstRating = participation(season.id(), 22L).getRating();
        int secondRating = participation(season.id(), 33L).getRating();
        int removedRating = participation(season.id(), 11L).getRating();

        playerService.removeFromSeason(season.id(), 11L, 999L);

        assertEquals(2, matchRepository.count());
        assertEquals(ownHistory, matchQueries.getFullMatchHistory(11L));
        assertEquals(firstHistory, matchQueries.getFullMatchHistory(22L));
        assertEquals(secondHistory, matchQueries.getFullMatchHistory(33L));
        assertEquals(firstRating, participation(season.id(), 22L).getRating());
        assertEquals(secondRating, participation(season.id(), 33L).getRating());
        assertEquals(1, participation(season.id(), 22L).getGamesPlayed());
        assertEquals(1, participation(season.id(), 33L).getGamesPlayed());
        var profile = playerService.getProfile(11L);
        assertTrue(profile.removed());
        assertEquals(999L, profile.removedBy());
        assertEquals(removedRating, profile.rating());
        assertEquals(2, profile.gamesPlayed());
        assertNull(profile.rank());
        assertTrue(registrationService.isRegistered(11L));
        assertEquals(List.of(33L, 22L), leaderboardService.getFullLeaderboardForActiveSeason().stream()
                .map(LeaderboardEntryDto::discordId).toList());
        var active = seasonRepository.findById(season.id()).orElseThrow();
        assertEquals(2, seasonPlayerRepository.findLeaderboardBySeason(active,
                org.springframework.data.domain.PageRequest.of(0, 1)).getTotalElements());
        assertEquals(2, seasonPlayerRepository.countBySeason(active));
        assertEquals(2, playerService.getAllRegisteredPlayersForActiveSeason().size());
        assertThrows(PlayerRemovedFromSeasonException.class,
                () -> registrationService.register(11L, "discord-11", "New name"));
        assertThrows(PlayerRemovedFromSeasonException.class,
                () -> matchService.confirmReportedMatch(22L, 11L, 5, 2));
        assertThrows(PlayerRemovedFromSeasonException.class,
                () -> playerService.removeFromSeason(season.id(), 11L, 888L));
        assertEquals(999L, participation(season.id(), 11L).getRemovedBy());

        // Explicit match rollback remains a separate admin action and can still use the archived participant.
        matchService.revertMatch(win.matchId());
        assertEquals(1000, participation(season.id(), 22L).getRating());
        assertEquals(0, participation(season.id(), 22L).getGamesPlayed());
        seasonService.finishActiveSeason();
        assertNull(participation(season.id(), 11L).getFinalRank());
        assertEquals(1, participation(season.id(), 33L).getFinalRank());
        assertEquals(List.of(33L), leaderboardService.getLeaderboardForSeason(season.id()).stream()
                .map(LeaderboardEntryDto::discordId).toList());

        SeasonDto next = createAndActivateSeason("Next");
        register(11L, "Removed");
        assertEquals(1000, playerService.getProfile(11L).rating());
        assertNull(playerService.getProfile(11L).removedBy());
        assertThrows(BusinessException.class, () -> playerService.removeFromSeason(season.id(), 11L, 999L));
        assertNull(participation(next.id(), 11L).getRemovedAt());
        assertEquals(999L, participation(season.id(), 11L).getRemovedBy());
    }

    @Test
    void registrationLifecycleUsesSeasonScopedIdentityAndPreservesFinishedSnapshot() {
        SeasonDto firstSeason = createAndActivateSeason("First");

        RegistrationResultDto first = registrationService.register(11L, "discord-one", "Scorpion");
        SeasonPlayerEntity firstParticipation = participation(firstSeason.id(), 11L);
        assertEquals(1000, firstParticipation.getRating());
        assertEquals(0, firstParticipation.getGamesPlayed());
        assertNull(firstParticipation.getFinalRank());
        assertEquals(1, playerRepository.count());

        assertThrows(
                BusinessException.class,
                () -> registrationService.register(11L, "discord-one", "AnotherName")
        );
        assertThrows(
                BusinessException.class,
                () -> registrationService.register(22L, "discord-two", "scorpion")
        );

        seasonService.finishActiveSeason();
        SeasonPlayerHistoryDto historical = seasonHistoryService
                .findPlayerInFinishedSeason(firstSeason.id(), 11L)
                .orElseThrow();
        assertNull(historical.finalRank());
        assertEquals("Без ранга", historical.tierName());
        assertThrows(
                SeasonNotActiveException.class,
                () -> registrationService.register(22L, "discord-two", "Sub-Zero")
        );

        SeasonDto secondSeason = createAndActivateSeason("Second");
        RegistrationResultDto second = registrationService.register(11L, "renamed-discord", "scorpion");

        assertEquals(secondSeason.id(), second.seasonId());
        assertEquals(first.playerId(), second.playerId());
        assertEquals(1, playerRepository.count());
        SeasonPlayerHistoryDto unchanged = seasonHistoryService
                .findPlayerInFinishedSeason(firstSeason.id(), 11L)
                .orElseThrow();
        assertEquals("Scorpion", unchanged.displayName());
        assertEquals(1000, unchanged.rating());
        assertNull(unchanged.finalRank());
    }

    @Test
    void leaderboardPaginationTieBreakAndFinalRanksUseDatabaseOrdering() {
        SeasonDto season = createAndActivateSeason("Ranked");
        register(11L, "First");
        register(22L, "Second");
        register(33L, "Third");
        register(44L, "Unplayed");
        setStanding(season.id(), 11L, 1200, 8);
        setStanding(season.id(), 22L, 1200, 10);
        setStanding(season.id(), 33L, 1200, 10);

        SeasonEntity seasonEntity = seasonRepository.findById(season.id()).orElseThrow();
        assertEquals(
                List.of("First", "Second", "Third", "Unplayed"),
                seasonPlayerRepository.findAllRegisteredBySeason(seasonEntity)
                        .stream()
                        .map(SeasonPlayerEntity::getDisplayName)
                        .toList()
        );

        List<Long> expectedOrder = List.of(
                playerRepository.findByDiscordId(22L).orElseThrow().getId(),
                playerRepository.findByDiscordId(33L).orElseThrow().getId(),
                playerRepository.findByDiscordId(11L).orElseThrow().getId()
        );
        List<LeaderboardEntryDto> full = leaderboardService.getFullLeaderboardForActiveSeason();
        PageDto<LeaderboardEntryDto> firstPage = leaderboardService.getLeaderboardForActiveSeason(0, 2);
        PageDto<LeaderboardEntryDto> secondPage = leaderboardService.getLeaderboardForActiveSeason(1, 2);

        assertEquals(expectedOrder, full.stream().map(LeaderboardEntryDto::playerId).toList());
        assertEquals(List.of(1, 2), firstPage.content().stream().map(LeaderboardEntryDto::rank).toList());
        assertEquals(List.of(3), secondPage.content().stream().map(LeaderboardEntryDto::rank).toList());
        assertEquals(2, firstPage.pageSize());
        assertEquals(3, firstPage.totalItems());

        SeasonDto finished = seasonService.finishActiveSeason();
        assertEquals(SeasonStatus.FINISHED, finished.status());
        assertNotNull(finished.endDate());
        List<LeaderboardEntryDto> historical = leaderboardService.getLeaderboardForSeason(season.id());
        assertEquals(expectedOrder, historical.stream().map(LeaderboardEntryDto::playerId).toList());
        assertEquals(List.of(1, 2, 3), historical.stream().map(LeaderboardEntryDto::rank).toList());
        assertNull(participation(season.id(), 44L).getFinalRank());
    }

    @Test
    void emptyLeaderboardAndFinishedSeasonHistoryBehaveDeterministically() {
        SeasonDto empty = createAndActivateSeason("Empty");
        assertTrue(leaderboardService.getFullLeaderboardForActiveSeason().isEmpty());
        seasonService.finishActiveSeason();
        seasonService.createNewSeason("Created only", null);

        assertEquals(List.of(empty.id()), seasonHistoryService.getFinishedSeasons()
                .stream().map(SeasonDto::id).toList());
        assertEquals(empty.id(), seasonHistoryService.getFinishedSeason(empty.id()).id());
        assertEquals(empty.seasonNumber(), seasonHistoryService
                .getFinishedSeasonByNumber(empty.seasonNumber()).seasonNumber());
        assertTrue(seasonHistoryService.getFinishedSeasonLeaderboard(empty.id()).isEmpty());
        assertTrue(seasonHistoryService.findPlayerInFinishedSeason(empty.id(), 999L).isEmpty());
    }

    @Test
    void matchPersistsAppliedFloorDeltaAndRollbackExactlyRestoresState() {
        SeasonDto season = createAndActivateSeason("Matches");
        register(11L, "Winner");
        register(22L, "Loser");
        setStanding(season.id(), 11L, 0, 10);
        setStanding(season.id(), 22L, 5, 10);

        MatchResult result = matchService.processMatchResult(11L, 22L, 5, 0);
        MatchEntity persisted = matchRepository.findById(result.matchId()).orElseThrow();

        assertEquals(0, result.newLoserRating());
        assertEquals(-5, persisted.getDeltaLoser());
        assertEquals(5 + persisted.getDeltaLoser(), result.newLoserRating());
        assertEquals(0, result.newWinnerRating() - persisted.getDeltaWinner());
        assertEquals(11, participation(season.id(), 11L).getGamesPlayed());
        assertEquals(11, participation(season.id(), 22L).getGamesPlayed());

        matchService.revertMatch(result.matchId());

        assertEquals(0, participation(season.id(), 11L).getRating());
        assertEquals(5, participation(season.id(), 22L).getRating());
        assertEquals(10, participation(season.id(), 11L).getGamesPlayed());
        assertEquals(10, participation(season.id(), 22L).getGamesPlayed());
        assertThrows(MatchNotFoundException.class, () -> matchService.revertMatch(result.matchId()));
    }

    @Test
    void finishedSeasonRejectsNewMatchesAndRollback() {
        createAndActivateSeason("Finished matches");
        register(11L, "Winner");
        register(22L, "Loser");
        MatchResult result = matchService.processMatchResult(11L, 22L, 5, 1);
        seasonService.finishActiveSeason();

        assertThrows(SeasonNotActiveException.class, () -> matchService.processMatchResult(11L, 22L, 5, 1));
        assertThrows(InvalidMatchException.class, () -> matchService.revertMatch(result.matchId()));
        assertEquals(1, matchRepository.count());
    }

    @Test
    void lifecycleRejectsEveryInvalidTransitionAndSecondActiveSeason() {
        SeasonDto created = seasonService.createNewSeason("Created", null);
        assertThrows(BusinessException.class, () -> seasonService.finishSeason(created.id()));
        SeasonDto active = seasonService.activateSeason(created.id());
        assertNotNull(active.startDate());
        assertThrows(BusinessException.class, () -> seasonService.activateSeason(created.id()));

        SeasonDto second = seasonService.createNewSeason("Second", null);
        assertThrows(BusinessException.class, () -> seasonService.activateSeason(second.id()));

        seasonService.finishSeason(created.id());
        assertThrows(BusinessException.class, () -> seasonService.finishSeason(created.id()));
        assertThrows(BusinessException.class, () -> seasonService.activateSeason(created.id()));
    }

    private SeasonDto createAndActivateSeason(String name) {
        SeasonDto created = seasonService.createNewSeason(name, null);
        return seasonService.activateSeason(created.id());
    }

    private void register(long discordId, String displayName) {
        registrationService.register(discordId, "discord-" + discordId, displayName);
    }

    private SeasonPlayerEntity participation(long seasonId, long discordId) {
        SeasonEntity season = seasonRepository.findById(seasonId).orElseThrow();
        PlayerEntity player = playerRepository.findByDiscordId(discordId).orElseThrow();
        return seasonPlayerRepository.findBySeasonAndPlayer(season, player).orElseThrow();
    }

    private void setStanding(long seasonId, long discordId, int rating, int gamesPlayed) {
        SeasonPlayerEntity standing = participation(seasonId, discordId);
        standing.setRating(rating);
        standing.setGamesPlayed(gamesPlayed);
        seasonPlayerRepository.saveAndFlush(standing);
    }
}
