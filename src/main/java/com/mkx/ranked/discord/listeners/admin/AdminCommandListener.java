package com.mkx.ranked.discord.listeners.admin;

import com.mkx.ranked.discord.DiscordErrorMessageMapper;
import com.mkx.ranked.discord.formatter.admin.AdminMessageFormatter;
import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.service.admin.AdminService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.Permission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.mkx.ranked.discord.listeners.common.InteractionReplies.replyMessageChunks;

@Component
public class AdminCommandListener extends ListenerAdapter {

    private static final Logger log = LoggerFactory.getLogger(AdminCommandListener.class);
    private static final String BUTTON_PREFIX = "admin:button:";
    private static final String MODAL_PREFIX = "admin:modal:";

    private final AdminService adminService;
    private final AdminMessageFormatter formatter;
    private final DiscordErrorMessageMapper errorMessageMapper;
    private final AdminSeasonHandler seasonHandler;
    private final AdminMatchHandler matchHandler;
    private final AdminPlayerHandler playerHandler;

    public AdminCommandListener(
            AdminService adminService,
            AdminMessageFormatter formatter,
            DiscordErrorMessageMapper errorMessageMapper,
            AdminSeasonHandler seasonHandler,
            AdminMatchHandler matchHandler,
            AdminPlayerHandler playerHandler
    ) {
        this.adminService = adminService;
        this.formatter = formatter;
        this.errorMessageMapper = errorMessageMapper;
        this.seasonHandler = seasonHandler;
        this.matchHandler = matchHandler;
        this.playerHandler = playerHandler;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!"admin".equalsIgnoreCase(event.getName())) {
            return;
        }
        if (!ensureAdminAccess(event, event)) {
            return;
        }

        executeAdminAction(event, "open menu", () -> event.replyEmbeds(formatter.adminMenu())
                .setComponents(rootAdminMenuRows())
                .setEphemeral(true)
                .queue());
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        if (!event.getComponentId().startsWith(BUTTON_PREFIX)) {
            return;
        }
        if (!ensureAdminAccess(event, event)) {
            return;
        }

        executeAdminAction(event, "button " + event.getComponentId(), () -> dispatchButton(event));
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        if (!event.getModalId().startsWith(MODAL_PREFIX)) {
            return;
        }
        if (!ensureAdminAccess(event, event)) {
            return;
        }

        executeAdminAction(event, "modal " + event.getModalId(), () -> dispatchModal(event));
    }

    @Override
    public void onEntitySelectInteraction(EntitySelectInteractionEvent event) {
        if (!AdminPlayerHandler.PLAYER_SELECT_ID.equals(event.getComponentId())
                && !event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_REMOVE_SELECT_PREFIX)
                && !event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_RESTORE_SELECT_PREFIX)) {
            return;
        }
        if (!ensureAdminAccess(event, event)) {
            return;
        }

        executeAdminAction(event, "player select", () -> {
            if (event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_REMOVE_SELECT_PREFIX)) {
                playerHandler.showPlayerRemovalConfirmation(event);
            } else if (event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_RESTORE_SELECT_PREFIX)) {
                playerHandler.showPlayerRestorationConfirmation(event);
            } else {
                playerHandler.showSelectedPlayer(event);
            }
        });
    }

    private void dispatchButton(ButtonInteractionEvent event) {
        if (event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_RESTORE_CONFIRM_PREFIX)) {
            playerHandler.restorePlayer(event);
            return;
        }
        if (event.getComponentId().startsWith(AdminPlayerHandler.PLAYER_REMOVE_CONFIRM_PREFIX)) {
            playerHandler.removePlayer(event);
            return;
        }
        switch (event.getComponentId()) {
            case "admin:button:manage_seasons" -> seasonHandler.showMenu(event);
            case "admin:button:manage_matches" -> matchHandler.showMenu(event);
            case "admin:button:manage_players" -> playerHandler.showMenu(event);
            case "admin:button:season_create" -> event.replyModal(seasonHandler.seasonCreateModal()).queue();
            case "admin:button:season_activate" -> event.replyModal(seasonHandler.seasonActivateModal()).queue();
            case "admin:button:season_finish" -> seasonHandler.finishSeason(event);
            case "admin:button:season_info" -> event.replyModal(seasonHandler.seasonInfoModal()).queue();
            case "admin:button:season_list" -> seasonHandler.showSeasonList(event);
            case "admin:button:season_update", "admin:button:season_planned_end" -> seasonHandler.openSeasonUpdateModal(event);
            case "admin:button:season_statistics" -> event.replyModal(seasonHandler.seasonStatisticsModal()).queue();
            case "admin:button:match_info" -> event.replyModal(matchHandler.matchModal("info")).queue();
            case "admin:button:match_delete" -> event.replyModal(matchHandler.matchModal("delete")).queue();
            case "admin:button:player_info" -> playerHandler.openPlayerSelect(event);
            case "admin:button:player_list" -> playerHandler.showRegisteredPlayers(event);
            case "admin:button:player_remove" -> playerHandler.openPlayerRemovalSelect(event);
            case "admin:button:player_restore" -> playerHandler.openPlayerRestorationSelect(event);
            case "admin:button:player_restore_cancel" -> event.editMessage("Восстановление игрока отменено.")
                    .setEmbeds(List.of()).setComponents(List.of()).queue();
            case "admin:button:player_remove_cancel" -> event.editMessage("Удаление игрока отменено.")
                    .setEmbeds(List.of()).setComponents(List.of()).queue();
            case "admin:button:leaderboard_publish" -> publishLeaderboard(event);
            default -> event.reply("Эта административная кнопка устарела. Откройте `/admin` заново.")
                    .setEphemeral(true)
                    .queue();
        }
    }

    private void dispatchModal(ModalInteractionEvent event) {
        switch (event.getModalId()) {
            case "admin:modal:season_create" -> seasonHandler.createSeason(event);
            case "admin:modal:season_activate" -> seasonHandler.activateSeason(event);
            case "admin:modal:season_info" -> seasonHandler.showSeasonInfo(event);
            case "admin:modal:season_update" -> seasonHandler.updateSeasonInfo(event);
            case "admin:modal:season_planned_end" -> seasonHandler.updatePlannedEndDate(event);
            case "admin:modal:season_statistics" -> seasonHandler.showPreviousSeasonStatistics(event);
            case "admin:modal:match_info" -> matchHandler.showMatchInfo(event);
            case "admin:modal:match_delete" -> matchHandler.deleteMatch(event);
            default -> event.reply("Эта административная форма устарела. Откройте `/admin` заново.")
                    .setEphemeral(true)
                    .queue();
        }
    }

    private List<ActionRow> rootAdminMenuRows() {
        return List.of(ActionRow.of(
                Button.primary("admin:button:leaderboard_publish", "Опубликовать рейтинг"),
                Button.secondary("admin:button:manage_seasons", "Управление сезонами"),
                Button.secondary("admin:button:manage_matches", "Управление матчами"),
                Button.secondary("admin:button:manage_players", "Управление игроками")
        ));
    }

    private void publishLeaderboard(IReplyCallback event) {
        SeasonDto activeSeason = adminService.getSeasonInfo(null);
        List<String> chunks = formatter.fullLeaderboard(
                activeSeason.seasonNumber(),
                adminService.getActiveSeasonLeaderboard()
        );
        replyMessageChunks(event, chunks, false);
    }

    private boolean ensureAdminAccess(GenericInteractionCreateEvent event, IReplyCallback replyCallback) {
        if (event.getGuild() == null
                || event.getMember() == null
                || !event.getMember().hasPermission(Permission.ADMINISTRATOR)) {
            replyCallback.reply("Команда доступна только администраторам сервера.")
                    .setEphemeral(true)
                    .queue();
            return false;
        }
        return true;
    }

    private void executeAdminAction(IReplyCallback event, String operation, Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            event.reply(errorMessageMapper.toUserMessage(e)).setEphemeral(true).queue();
        } catch (IllegalArgumentException e) {
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? "Некорректные параметры административной операции."
                    : e.getMessage();
            event.reply(message).setEphemeral(true).queue();
        } catch (Exception e) {
            log.error("ADMIN DISCORD ERROR: failed to execute {}", operation, e);
            event.reply(errorMessageMapper.internalError()).setEphemeral(true).queue();
        }
    }
}
