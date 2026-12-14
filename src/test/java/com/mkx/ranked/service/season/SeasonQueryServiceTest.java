package com.mkx.ranked.service.season;

import com.mkx.ranked.exception.SeasonNotActiveException;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.repository.SeasonRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SeasonQueryServiceTest {

    private final SeasonRepository seasonRepository = mock(SeasonRepository.class);
    private final SeasonQueryService service = new SeasonQueryService(seasonRepository);

    @Test
    void returnsAllSeasonsNewestFirstWithInternalIds() {
        SeasonEntity newest = season(90L, 9, SeasonStatus.ACTIVE);
        SeasonEntity older = season(80L, 8, SeasonStatus.FINISHED);
        when(seasonRepository.findAllByOrderBySeasonNumberDesc()).thenReturn(List.of(newest, older));

        List<SeasonDto> result = service.getAllSeasons();

        assertEquals(List.of(9, 8), result.stream().map(SeasonDto::seasonNumber).toList());
        assertEquals(List.of(90L, 80L), result.stream().map(SeasonDto::id).toList());
    }

    @Test
    void activeSeasonReadLockUsesTheRepositoryLockQuery() {
        SeasonEntity active = season(90L, 9, SeasonStatus.ACTIVE);
        when(seasonRepository.findByStatusForReadLock(SeasonStatus.ACTIVE)).thenReturn(Optional.of(active));

        assertEquals(active, service.getActiveSeasonEntityForReadLock());
        verify(seasonRepository).findByStatusForReadLock(SeasonStatus.ACTIVE);
        verify(seasonRepository, never()).findByStatus(any());
    }

    @Test
    void missingActiveSeasonHasTheSameBusinessError() {
        when(seasonRepository.findByStatus(SeasonStatus.ACTIVE)).thenReturn(Optional.empty());
        when(seasonRepository.findByStatusForReadLock(SeasonStatus.ACTIVE)).thenReturn(Optional.empty());

        assertThrows(SeasonNotActiveException.class, service::getActiveSeasonEntity);
        assertThrows(SeasonNotActiveException.class, service::getActiveSeasonEntityForReadLock);
    }

    private SeasonEntity season(long id, int number, SeasonStatus status) {
        SeasonEntity season = new SeasonEntity(number, "Season " + number, null);
        ReflectionTestUtils.setField(season, "id", id);
        season.setStatus(status);
        return season;
    }
}
