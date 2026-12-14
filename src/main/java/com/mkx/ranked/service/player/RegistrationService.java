package com.mkx.ranked.service.player;

import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.exception.PlayerNotFoundException;
import com.mkx.ranked.exception.PlayerNotRegisteredException;
import com.mkx.ranked.model.dto.RegistrationResultDto;
import com.mkx.ranked.model.PlayerEntity;
import com.mkx.ranked.model.SeasonEntity;
import com.mkx.ranked.model.SeasonPlayerEntity;
import com.mkx.ranked.repository.PlayerRepository;
import com.mkx.ranked.repository.SeasonPlayerRepository;
import com.mkx.ranked.service.leaderboard.LeaderboardUpdateRequests;
import com.mkx.ranked.service.season.SeasonQueryService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class RegistrationService {

    private final PlayerRepository playerRepository;
    private final SeasonPlayerRepository seasonPlayerRepository;
    private final SeasonQueryService seasonQueries;
    private final LeaderboardUpdateRequests leaderboardUpdates;

    public RegistrationService(
            PlayerRepository playerRepository,
            SeasonPlayerRepository seasonPlayerRepository,
            SeasonQueryService seasonQueries,
            LeaderboardUpdateRequests leaderboardUpdates
    ) {
        this.playerRepository = playerRepository;
        this.seasonPlayerRepository = seasonPlayerRepository;
        this.seasonQueries = seasonQueries;
        this.leaderboardUpdates = leaderboardUpdates;
    }

    @Transactional(readOnly = true)
    public boolean isRegistered(long discordId) {
        // An excluded player still has a registration and opens the read-only /ranked menu.
        validateDiscordId(discordId);
        SeasonEntity season = seasonQueries.getActiveSeasonEntity();
        return playerRepository.findByDiscordId(discordId)
                .map(player -> seasonPlayerRepository.existsBySeasonAndPlayer(season, player))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public RegistrationResultDto getCurrentRegistration(long discordId) {
        validateDiscordId(discordId);
        SeasonEntity season = seasonQueries.getActiveSeasonEntity();
        PlayerEntity player = playerRepository.findByDiscordId(discordId)
                .orElseThrow(() -> new PlayerNotFoundException(discordId));
        SeasonPlayerEntity seasonPlayer = seasonPlayerRepository.findBySeasonAndPlayer(season, player)
                .orElseThrow(() -> new PlayerNotRegisteredException(discordId));
        return toResult(player, seasonPlayer, season);
    }

    @Transactional
    public RegistrationResultDto register(long discordId, String discordUsername, String requestedUsername) {
        validateDiscordId(discordId);
        String displayName = normalizeGameUsername(requestedUsername);
        String currentDiscordUsername = normalizeDiscordUsername(discordUsername, displayName);
        SeasonEntity season = seasonQueries.getActiveSeasonEntityForReadLock();

        Optional<PlayerEntity> existingPlayer = playerRepository.findByDiscordId(discordId);
        if (existingPlayer.isPresent()) {
            seasonPlayerRepository.findBySeasonAndPlayer(season, existingPlayer.get()).ifPresent(participant -> {
                participant.requireParticipationAllowed();
                throw new BusinessException("You are already registered in the current season.");
            });
        }
        if (seasonPlayerRepository.existsBySeasonAndDisplayNameIgnoreCase(season, displayName)) {
            throw new BusinessException(
                    "Username '" + displayName + "' is already registered in the current season."
            );
        }

        PlayerEntity player = existingPlayer
                .orElseGet(() -> new PlayerEntity(discordId, currentDiscordUsername));
        player.setUsername(currentDiscordUsername);
        PlayerEntity savedPlayer;
        SeasonPlayerEntity seasonPlayer;
        try {
            savedPlayer = playerRepository.save(player);
            seasonPlayer = seasonPlayerRepository.saveAndFlush(
                    new SeasonPlayerEntity(savedPlayer, season, displayName)
            );
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uq_season_player_display_name_ci")) {
                throw new BusinessException(
                        "Username '" + displayName + "' is already registered in the current season."
                );
            }
            if (hasConstraint(exception, "players_discord_id_key", "uq_season_player")) {
                throw new BusinessException("You are already registered in the current season.");
            }
            throw exception;
        }
        return toResult(savedPlayer, seasonPlayer, season);
    }

    @Transactional
    public RegistrationResultDto updateCurrentSeasonDisplayName(
            long discordId,
            String requestedUsername
    ) {
        validateDiscordId(discordId);
        String displayName = normalizeGameUsername(requestedUsername);
        SeasonEntity season = seasonQueries.getActiveSeasonEntityForReadLock();
        PlayerEntity player = playerRepository.findByDiscordId(discordId)
                .orElseThrow(() -> new PlayerNotFoundException(discordId));
        SeasonPlayerEntity seasonPlayer = seasonPlayerRepository
                .findAllBySeasonAndPlayerInForUpdate(season, List.of(player))
                .stream().findFirst()
                .orElseThrow(() -> new PlayerNotRegisteredException(discordId));
        seasonPlayer.requireParticipationAllowed();

        if (!seasonPlayer.getDisplayName().equalsIgnoreCase(displayName)
                && seasonPlayerRepository.existsBySeasonAndDisplayNameIgnoreCase(season, displayName)) {
            throw duplicateDisplayName(displayName);
        }

        seasonPlayer.setDisplayName(displayName);
        try {
            seasonPlayerRepository.saveAndFlush(seasonPlayer);
        } catch (DataIntegrityViolationException exception) {
            if (hasConstraint(exception, "uq_season_player_display_name_ci")) {
                throw duplicateDisplayName(displayName);
            }
            throw exception;
        }
        if (seasonPlayer.getGamesPlayed() > 0) {
            leaderboardUpdates.request(season.getId());
        }
        return toResult(player, seasonPlayer, season);
    }

    private boolean hasConstraint(Throwable throwable, String... constraintNames) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ConstraintViolationException constraintViolation) {
                for (String constraintName : constraintNames) {
                    if (constraintName.equalsIgnoreCase(constraintViolation.getConstraintName())) {
                        return true;
                    }
                }
            }

            String message = current.getMessage();
            if (message != null) {
                String normalizedMessage = message.toLowerCase(Locale.ROOT);
                for (String constraintName : constraintNames) {
                    if (normalizedMessage.contains(constraintName.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private RegistrationResultDto toResult(
            PlayerEntity player,
            SeasonPlayerEntity seasonPlayer,
            SeasonEntity season
    ) {
        return new RegistrationResultDto(
                player.getId(),
                player.getDiscordId(),
                player.getUsername(),
                seasonPlayer.getDisplayName(),
                season.getId(),
                season.getSeasonNumber(),
                seasonPlayer.getRating(),
                seasonPlayer.getGamesPlayed()
        );
    }

    private String normalizeGameUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new BusinessException("Username must not be blank.");
        }
        String normalizedUsername = username.trim();
        if (normalizedUsername.length() < 2 || normalizedUsername.length() > 32) {
            throw new BusinessException("Username must contain between 2 and 32 characters.");
        }
        return normalizedUsername;
    }

    private BusinessException duplicateDisplayName(String displayName) {
        return new BusinessException(
                "Username '" + displayName + "' is already registered in the current season."
        );
    }

    private String normalizeDiscordUsername(String discordUsername, String fallback) {
        return discordUsername == null || discordUsername.isBlank()
                ? fallback
                : discordUsername.trim();
    }

    private void validateDiscordId(long discordId) {
        if (discordId <= 0) {
            throw new BusinessException("Discord ID must be positive.");
        }
    }
}
