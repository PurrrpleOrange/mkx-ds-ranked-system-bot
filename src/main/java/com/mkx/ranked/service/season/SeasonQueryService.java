package com.mkx.ranked.service.season;

import com.mkx.ranked.exception.SeasonNotActiveException;
import com.mkx.ranked.exception.SeasonNotFoundException;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.repository.SeasonRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SeasonQueryService {

    private final SeasonRepository seasonRepository;

    public SeasonQueryService(SeasonRepository seasonRepository) {
        this.seasonRepository = seasonRepository;
    }

    @Transactional(readOnly = true)
    public SeasonEntity getActiveSeasonEntity() {
        return seasonRepository.findByStatus(SeasonStatus.ACTIVE)
                .orElseThrow(SeasonNotActiveException::new);
    }

    @Transactional(readOnly = true)
    public SeasonEntity getCurrentSeasonEntity() {
        return getActiveSeasonEntity();
    }

    @Transactional
    public SeasonEntity getActiveSeasonEntityForReadLock() {
        return seasonRepository.findByStatusForReadLock(SeasonStatus.ACTIVE)
                .orElseThrow(SeasonNotActiveException::new);
    }

    @Transactional(readOnly = true)
    public SeasonDto getCurrentSeason() {
        return getActiveSeason();
    }

    @Transactional(readOnly = true)
    public SeasonDto getActiveSeason() {
        return SeasonMapper.toDto(getActiveSeasonEntity());
    }

    @Transactional(readOnly = true)
    public SeasonDto getSeasonById(long seasonId) {
        return SeasonMapper.toDto(getSeasonEntityById(seasonId));
    }

    @Transactional(readOnly = true)
    public SeasonEntity getSeasonEntityById(long seasonId) {
        return seasonRepository.findById(seasonId)
                .orElseThrow(() -> new SeasonNotFoundException(seasonId));
    }

    @Transactional(readOnly = true)
    public SeasonDto getSeasonByNumber(Integer seasonNumber) {
        return findSeason(seasonNumber);
    }

    @Transactional(readOnly = true)
    public List<SeasonDto> getAllSeasons() {
        return seasonRepository.findAllByOrderBySeasonNumberDesc()
                .stream()
                .map(SeasonMapper::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public SeasonDto findSeason(Integer seasonNumber) {
        return seasonRepository.findBySeasonNumber(seasonNumber)
                .map(SeasonMapper::toDto)
                .orElseThrow(() -> new SeasonNotFoundException(seasonNumber));
    }
}
