package com.mkx.ranked.service;

import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.exception.SeasonNotActiveException;
import com.mkx.ranked.exception.SeasonNotFoundException;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.repository.SeasonRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class SeasonService {

    private static final Logger log = LoggerFactory.getLogger(SeasonService.class);

    private final SeasonRepository seasonRepository;
    private final SeasonPlayerRepository seasonPlayerRepository;
    private final LeaderboardUpdateRequests leaderboardUpdates;

    public SeasonService(
            SeasonRepository seasonRepository,
            SeasonPlayerRepository seasonPlayerRepository,
            LeaderboardUpdateRequests leaderboardUpdates
    ) {
        this.seasonRepository = seasonRepository;
        this.seasonPlayerRepository = seasonPlayerRepository;
        this.leaderboardUpdates = leaderboardUpdates;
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
        return toDto(getActiveSeasonEntity());
    }

    @Transactional(readOnly = true)
    public SeasonDto getSeasonById(long seasonId) {
        return toDto(getSeasonEntityById(seasonId));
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
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public SeasonDto createNewSeason(String name, LocalDateTime plannedEndDate) {
        int nextSeasonNumber = Math.toIntExact(seasonRepository.getNextSeasonNumber());
        return createNewSeason(nextSeasonNumber, name, plannedEndDate);
    }

    @Transactional
    public SeasonDto createNewSeason(Integer seasonNumber, String name, LocalDateTime plannedEndDate) {
        int normalizedSeasonNumber = normalizeSeasonNumber(seasonNumber);
        String normalizedName = normalizeSeasonName(name);
        if (seasonRepository.existsBySeasonNumber(normalizedSeasonNumber)) {
            throw duplicateSeasonNumber(normalizedSeasonNumber);
        }

        SeasonEntity season = new SeasonEntity(normalizedSeasonNumber, normalizedName, plannedEndDate);
        SeasonEntity saved;
        try {
            saved = seasonRepository.saveAndFlush(season);
        } catch (DataIntegrityViolationException exception) {
            throw duplicateSeasonNumber(normalizedSeasonNumber);
        }
        log.info("SEASON SUCCESS: created season #{} ({})", saved.getSeasonNumber(), saved.getName());
        return toDto(saved);
    }

    @Transactional
    public SeasonDto activateSeason(long seasonId) {
        SeasonEntity season = seasonRepository.findByIdForUpdate(seasonId)
                .orElseThrow(() -> new SeasonNotFoundException(seasonId));
        return activateSeason(season, null);
    }

    @Transactional
    public SeasonDto activateSeasonByNumber(Integer seasonNumber, long announcementChannelId) {
        SeasonEntity season = seasonRepository.findBySeasonNumberForUpdate(seasonNumber)
                .orElseThrow(() -> new SeasonNotFoundException(seasonNumber));
        return activateSeason(season, announcementChannelId);
    }

    @Transactional
    public SeasonDto updatePlannedEndDate(LocalDateTime newPlannedEndDate) {
        if (newPlannedEndDate == null) {
            throw new BusinessException("Planned end date must not be null.");
        }
        SeasonEntity currentSeason = seasonRepository.findByStatusForUpdate(SeasonStatus.ACTIVE)
                .orElseThrow(SeasonNotActiveException::new);
        currentSeason.setPlannedEndDate(newPlannedEndDate);
        SeasonEntity saved = seasonRepository.save(currentSeason);
        log.info("SEASON SUCCESS: updated planned end date for season #{}", currentSeason.getSeasonNumber());
        return toDto(saved);
    }

    @Transactional
    public SeasonDto updateActiveSeasonInfo(
            Integer seasonNumber,
            String name,
            LocalDateTime plannedEndDate
    ) {
        int normalizedSeasonNumber = normalizeSeasonNumber(seasonNumber);
        String normalizedName = normalizeSeasonName(name);
        SeasonEntity currentSeason = seasonRepository.findByStatusForUpdate(SeasonStatus.ACTIVE)
                .orElseThrow(SeasonNotActiveException::new);
        if (!currentSeason.getSeasonNumber().equals(normalizedSeasonNumber)
                && seasonRepository.existsBySeasonNumberAndIdNot(
                        normalizedSeasonNumber,
                        currentSeason.getId()
                )) {
            throw duplicateSeasonNumber(normalizedSeasonNumber);
        }
        currentSeason.setSeasonNumber(normalizedSeasonNumber);
        currentSeason.setName(normalizedName);
        currentSeason.setPlannedEndDate(plannedEndDate);
        SeasonEntity saved;
        try {
            saved = seasonRepository.saveAndFlush(currentSeason);
        } catch (DataIntegrityViolationException exception) {
            throw duplicateSeasonNumber(normalizedSeasonNumber);
        }
        leaderboardUpdates.request(saved.getId());
        log.info("SEASON SUCCESS: updated information for season #{}", currentSeason.getSeasonNumber());
        return toDto(saved);
    }

    @Transactional
    public SeasonDto finishActiveSeason() {
        SeasonEntity currentSeason = seasonRepository.findByStatusForUpdate(SeasonStatus.ACTIVE)
                .orElseThrow(SeasonNotActiveException::new);
        return finishSeason(currentSeason);
    }

    @Transactional
    public boolean endCurrentSeason() {
        finishActiveSeason();
        return true;
    }

    @Transactional
    public SeasonDto finishSeason(long seasonId) {
        SeasonEntity season = seasonRepository.findByIdForUpdate(seasonId)
                .orElseThrow(() -> new SeasonNotFoundException(seasonId));
        return finishSeason(season);
    }

    @Transactional
    public SeasonDto finishSeasonByNumber(Integer seasonNumber) {
        SeasonEntity season = seasonRepository.findBySeasonNumberForUpdate(seasonNumber)
                .orElseThrow(() -> new SeasonNotFoundException(seasonNumber));
        return finishSeason(season);
    }

    @Transactional(readOnly = true)
    public SeasonDto findSeason(Integer seasonNumber) {
        return seasonRepository.findBySeasonNumber(seasonNumber)
                .map(this::toDto)
                .orElseThrow(() -> new SeasonNotFoundException(seasonNumber));
    }

    SeasonDto toDto(SeasonEntity season) {
        return new SeasonDto(
                season.getId(),
                season.getSeasonNumber(),
                season.getName(),
                season.getStatus(),
                season.getStartDate(),
                season.getPlannedEndDate(),
                season.getEndDate()
        );
    }

    private SeasonDto activateSeason(SeasonEntity season, Long announcementChannelId) {
        if (season.getStatus() != SeasonStatus.CREATED) {
            throw new BusinessException("Only CREATED seasons can be activated.");
        }

        if (seasonRepository.countByStatus(SeasonStatus.ACTIVE) > 0) {
            throw new BusinessException("There is already an active ranked season.");
        }

        season.setStatus(SeasonStatus.ACTIVE);
        season.setStartDate(LocalDateTime.now());
        season.setEndDate(null);
        SeasonEntity saved;
        try {
            saved = seasonRepository.saveAndFlush(season);
        } catch (DataIntegrityViolationException exception) {
            throw new BusinessException("There is already an active ranked season.");
        }
        leaderboardUpdates.request(saved.getId(), announcementChannelId);
        log.info("SEASON SUCCESS: activated season #{}", saved.getSeasonNumber());
        return toDto(saved);
    }

    private String normalizeSeasonName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException("Season name must not be blank.");
        }
        String normalizedName = name.trim();
        if (normalizedName.length() > 100) {
            throw new BusinessException("Season name must not exceed 100 characters.");
        }
        return normalizedName;
    }

    private int normalizeSeasonNumber(Integer seasonNumber) {
        if (seasonNumber == null || seasonNumber <= 0) {
            throw new BusinessException("Season number must be a positive integer.");
        }
        return seasonNumber;
    }

    private BusinessException duplicateSeasonNumber(int seasonNumber) {
        return new BusinessException("Season #" + seasonNumber + " already exists.");
    }

    private SeasonDto finishSeason(SeasonEntity season) {
        if (season.getStatus() != SeasonStatus.ACTIVE) {
            throw new BusinessException("Only ACTIVE seasons can be finished.");
        }

        List<SeasonPlayerEntity> standings = seasonPlayerRepository.findLeaderboardBySeason(season);
        for (int i = 0; i < standings.size(); i++) {
            standings.get(i).setFinalRank(i + 1);
        }

        season.setStatus(SeasonStatus.FINISHED);
        season.setEndDate(LocalDateTime.now());
        seasonPlayerRepository.saveAll(standings);
        SeasonEntity saved = seasonRepository.save(season);

        leaderboardUpdates.request(saved.getId());
        log.info("SEASON SUCCESS: finished season #{}", saved.getSeasonNumber());
        return toDto(saved);
    }
}
