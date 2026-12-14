package com.mkx.ranked.discord.listeners.ranked;

import com.mkx.ranked.discord.DiscordErrorMessageMapper;
import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.service.player.RegistrationService;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RankedCommandListener extends ListenerAdapter {

    private static final Logger log = LoggerFactory.getLogger(RankedCommandListener.class);
    private final RegistrationService registrationService;
    private final DiscordErrorMessageMapper errorMessageMapper;
    private final RankedProfileHandler profileHandler;
    private final RankedStatisticsHandler statisticsHandler;
    private final RankedMatchReportHandler matchReportHandler;

    public RankedCommandListener(
            RegistrationService registrationService,
            DiscordErrorMessageMapper errorMessageMapper,
            RankedProfileHandler profileHandler,
            RankedStatisticsHandler statisticsHandler,
            RankedMatchReportHandler matchReportHandler
    ) {
        this.registrationService = registrationService;
        this.errorMessageMapper = errorMessageMapper;
        this.profileHandler = profileHandler;
        this.statisticsHandler = statisticsHandler;
        this.matchReportHandler = matchReportHandler;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!event.getName().equalsIgnoreCase("ranked")) {
            return;
        }

        execute(event, "/ranked", () -> {
            long discordId = event.getUser().getIdLong();
            if (!registrationService.isRegistered(discordId)) {
                profileHandler.openRegistrationModal(event);
                return;
            }

            profileHandler.showRankedMenu(event);
        });
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        String componentId = event.getComponentId();

        execute(event, componentId, () -> {
            switch (componentId) {
                case "btn:match_history" -> statisticsHandler.openMatchHistoryMenu(event);
                case "btn:history:self" -> statisticsHandler.showOwnMatchHistory(event);
                case "btn:history:player" -> statisticsHandler.openHistoryPlayerSelect(event);
                case "btn:leaderboard" -> statisticsHandler.handleLeaderboard(event);
                case "btn:report_match" -> matchReportHandler.handleReportMatchButton(event);
                case "btn:edit_profile" -> profileHandler.openProfileEditModal(event);
                default -> {
                }
            }
        });
    }

    @Override
    public void onEntitySelectInteraction(EntitySelectInteractionEvent event) {
        execute(event, event.getComponentId(), () -> {
            switch (event.getComponentId()) {
                case "select:opponent_report" -> matchReportHandler.handleOpponentSelection(event);
                case "select:history_player" -> statisticsHandler.showSelectedPlayerMatchHistory(event);
                default -> {
                }
            }
        });
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        execute(event, event.getModalId(), () -> {
            if (event.getModalId().startsWith("modal:report_match:")) {
                matchReportHandler.submitMatchReport(event);
                return;
            }
            switch (event.getModalId()) {
                case "modal:edit_profile" -> profileHandler.updateProfile(event);
                case "modal:register_user" -> profileHandler.register(event);
                default -> {
                }
            }
        });
    }

    private void execute(IReplyCallback event, String operation, Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            event.reply(errorMessageMapper.toUserMessage(e)).setEphemeral(true).queue();
        } catch (Exception e) {
            log.error("DISCORD ERROR: failed to execute {}", operation, e);
            event.reply(errorMessageMapper.internalError()).setEphemeral(true).queue();
        }
    }
}