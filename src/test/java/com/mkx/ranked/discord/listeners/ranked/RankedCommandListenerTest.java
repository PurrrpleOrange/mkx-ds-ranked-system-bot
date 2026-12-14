package com.mkx.ranked.discord.listeners.ranked;

import com.mkx.ranked.discord.DiscordErrorMessageMapper;
import com.mkx.ranked.discord.formatter.ranked.RankedMatchFormatter;
import com.mkx.ranked.discord.formatter.ranked.RankedMessageFormatter;
import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.exception.PlayerNotRegisteredException;
import com.mkx.ranked.exception.PlayerRemovedFromSeasonException;
import com.mkx.ranked.model.dto.MatchReportPreviewDto;
import com.mkx.ranked.model.dto.PlayerProfileDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.service.leaderboard.LeaderboardService;
import com.mkx.ranked.service.match.MatchQueryService;
import com.mkx.ranked.service.player.PlayerService;
import com.mkx.ranked.service.player.RegistrationService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RankedCommandListenerTest {

    private PlayerService playerService;
    private RegistrationService registrationService;
    private LeaderboardService leaderboardService;
    private MatchQueryService matchQueries;
    private RankedMessageFormatter formatter;
    private DiscordErrorMessageMapper errorMessageMapper;
    private RankedCommandListener listener;

    @BeforeEach
    void setUp() {
        playerService = mock(PlayerService.class);
        registrationService = mock(RegistrationService.class);
        leaderboardService = mock(LeaderboardService.class);
        matchQueries = mock(MatchQueryService.class);
        formatter = mock(RankedMessageFormatter.class);
        errorMessageMapper = mock(DiscordErrorMessageMapper.class);
        listener = new RankedCommandListener(
                registrationService,
                errorMessageMapper,
                new RankedProfileHandler(playerService, registrationService, formatter),
                new RankedStatisticsHandler(leaderboardService, matchQueries, formatter),
                new RankedMatchReportHandler(playerService, matchQueries, new RankedMatchFormatter())
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void removedUserGetsNoticeAndOnlyStatisticsButtonsFromRanked() {
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class, RETURNS_DEEP_STUBS);
        when(event.getName()).thenReturn("ranked");
        when(event.getUser().getIdLong()).thenReturn(11L);
        when(registrationService.isRegistered(11L)).thenReturn(true);
        var season = new SeasonDto(1L, 1, "Season", SeasonStatus.ACTIVE, null, null, null);
        var profile = new PlayerProfileDto(1L, 11L, "Scorpion", 1100, 5, null, "Без ранга", "⚪",
                season, LocalDateTime.now(), 999L);
        when(playerService.getProfile(11L)).thenReturn(profile);
        var embed = new RankedMessageFormatter().rankedMenu(profile);
        when(formatter.rankedMenu(profile)).thenReturn(embed);

        listener.onSlashCommandInteraction(event);

        ArgumentCaptor<List<ActionRow>> rows = ArgumentCaptor.forClass(List.class);
        verify(event.replyEmbeds(embed)).setComponents(rows.capture());
        assertEquals(List.of("btn:match_history", "btn:leaderboard"), rows.getValue().stream()
                .flatMap(row -> row.getComponents().stream()).map(component -> ((Button) component).getCustomId())
                .toList());
        verify(event, never()).replyModal(any(Modal.class));
    }

    @Test
    void staleReportButtonCannotStartMatchForRemovedUser() {
        var event = buttonEvent("btn:report_match");
        when(event.getUser().getIdLong()).thenReturn(11L);
        var error = new PlayerRemovedFromSeasonException(11L, 999L);
        doThrow(error).when(playerService).requireParticipationAllowed(11L);
        when(errorMessageMapper.toUserMessage(error)).thenReturn(error.getMessage());

        listener.onButtonInteraction(event);

        verify(event).reply(error.getMessage());
        verify(event, never()).reply("С кем был сыгран матч?");
    }

    @Test
    void historyButtonOnlyOpensHistoryChoiceMenu() {
        ButtonInteractionEvent event = buttonEvent("btn:match_history");

        listener.onButtonInteraction(event);

        verify(event).reply("Какую историю матчей показать?");
        verify(matchQueries, never()).getFullMatchHistory(anyLong());
    }

    @Test
    void selfHistoryUsesClickingUsersDiscordIdAndExistingEmptyMessage() {
        ButtonInteractionEvent event = buttonEvent("btn:history:self");
        when(event.getUser().getIdLong()).thenReturn(11L);
        when(matchQueries.getFullMatchHistory(11L)).thenReturn(List.of());

        listener.onButtonInteraction(event);

        verify(matchQueries).getFullMatchHistory(11L);
        verify(event).reply("У вас пока нет сыгранных матчей в текущем сезоне.");
    }

    @Test
    void selectedPlayerHistoryUsesDiscordUserSelectValue() {
        EntitySelectInteractionEvent event = entitySelectEvent("select:history_player");
        User selectedPlayer = mock(User.class);
        when(selectedPlayer.getIdLong()).thenReturn(22L);
        when(event.getMentions().getUsers()).thenReturn(List.of(selectedPlayer));
        when(matchQueries.getFullMatchHistory(22L)).thenReturn(List.of());

        listener.onEntitySelectInteraction(event);

        verify(matchQueries).getFullMatchHistory(22L);
        verify(event).reply("У выбранного игрока пока нет сыгранных матчей в текущем сезоне.");
    }

    @Test
    void unregisteredSelectedPlayerIsMappedThroughDiscordErrorMapper() {
        EntitySelectInteractionEvent event = entitySelectEvent("select:history_player");
        User selectedPlayer = mock(User.class);
        BusinessException exception = new PlayerNotRegisteredException(22L);
        when(selectedPlayer.getIdLong()).thenReturn(22L);
        when(event.getMentions().getUsers()).thenReturn(List.of(selectedPlayer));
        when(matchQueries.getFullMatchHistory(22L)).thenThrow(exception);
        when(errorMessageMapper.toUserMessage(exception)).thenReturn("Игрок не зарегистрирован.");

        listener.onEntitySelectInteraction(event);

        verify(errorMessageMapper).toUserMessage(exception);
        verify(event).reply("Игрок не зарегистрирован.");
    }

    @Test
    void opponentReportSelectKeepsItsExistingFlow() {
        EntitySelectInteractionEvent event = entitySelectEvent("select:opponent_report");
        User opponent = mock(User.class);
        when(opponent.getId()).thenReturn("22");
        when(opponent.getName()).thenReturn("opponent");
        when(event.getMentions().getUsers()).thenReturn(List.of(opponent));

        listener.onEntitySelectInteraction(event);

        verify(event).replyModal(any(Modal.class));
        verify(matchQueries, never()).getFullMatchHistory(anyLong());
    }


    @Test
    void submittedReportUsesExistingConfirmationAndRejectionIds() {
        var event = mock(ModalInteractionEvent.class, RETURNS_DEEP_STUBS);
        when(event.getModalId()).thenReturn("modal:report_match:22");
        when(event.getUser().getIdLong()).thenReturn(11L);
        ModalMapping myScore = mock(ModalMapping.class);
        ModalMapping opponentScore = mock(ModalMapping.class);
        when(event.getValue("my_score_input")).thenReturn(myScore);
        when(event.getValue("opponent_score_input")).thenReturn(opponentScore);
        when(myScore.getAsString()).thenReturn("5");
        when(opponentScore.getAsString()).thenReturn("2");
        var preview = new MatchReportPreviewDto(11L, 22L, "Scorpion", "Sub-Zero", 5, 2);
        when(matchQueries.prepareMatchReport(11L, 22L, 5, 2)).thenReturn(preview);

        listener.onModalInteraction(event);

        var embed = new RankedMatchFormatter().matchReportConfirmation(preview);
        ArgumentCaptor<ActionRow> row = ArgumentCaptor.forClass(ActionRow.class);
        verify(event.replyEmbeds(embed)).setComponents(row.capture());
        assertEquals(List.of("confirm_match:11:22:5:2", "reject_match:11:22"),
                row.getValue().getComponents().stream()
                        .map(component -> ((Button) component).getCustomId()).toList());
        verify(matchQueries).prepareMatchReport(11L, 22L, 5, 2);
    }

    @Test
    void submittedReportRejectsNonNumericScoreBeforeCallingService() {
        var event = mock(ModalInteractionEvent.class, RETURNS_DEEP_STUBS);
        when(event.getModalId()).thenReturn("modal:report_match:22");
        ModalMapping myScore = mock(ModalMapping.class);
        ModalMapping opponentScore = mock(ModalMapping.class);
        when(event.getValue("my_score_input")).thenReturn(myScore);
        when(event.getValue("opponent_score_input")).thenReturn(opponentScore);
        when(myScore.getAsString()).thenReturn("x");
        when(opponentScore.getAsString()).thenReturn("2");

        listener.onModalInteraction(event);

        verify(event).reply("Счет должен быть указан целыми числами.");
        verify(matchQueries, never()).prepareMatchReport(anyLong(), anyLong(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }
    private ButtonInteractionEvent buttonEvent(String componentId) {
        ButtonInteractionEvent event = mock(ButtonInteractionEvent.class, RETURNS_DEEP_STUBS);
        when(event.getComponentId()).thenReturn(componentId);
        return event;
    }

    private EntitySelectInteractionEvent entitySelectEvent(String componentId) {
        EntitySelectInteractionEvent event = mock(EntitySelectInteractionEvent.class, RETURNS_DEEP_STUBS);
        when(event.getComponentId()).thenReturn(componentId);
        return event;
    }
}
