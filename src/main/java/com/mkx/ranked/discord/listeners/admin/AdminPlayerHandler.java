package com.mkx.ranked.discord.listeners.admin;

import com.mkx.ranked.discord.formatter.admin.AdminPlayerFormatter;
import com.mkx.ranked.exception.BusinessException;
import com.mkx.ranked.model.dto.AdminPlayerDto;
import com.mkx.ranked.model.dto.PlayerProfileDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.service.admin.AdminService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.mkx.ranked.discord.listeners.common.InteractionInputs.parsePositiveLong;
import static com.mkx.ranked.discord.listeners.common.InteractionReplies.replyMessageChunks;

@Component
class AdminPlayerHandler {

    private static final Logger log = LoggerFactory.getLogger(AdminPlayerHandler.class);

    static final String PLAYER_SELECT_ID = "admin:select:player_info";
    static final String PLAYER_REMOVE_SELECT_PREFIX = "admin:select:player_remove:";
    static final String PLAYER_REMOVE_CONFIRM_PREFIX = "admin:button:player_remove_confirm:";
    static final String PLAYER_RESTORE_SELECT_PREFIX = "admin:select:player_restore:";
    static final String PLAYER_RESTORE_CONFIRM_PREFIX = "admin:button:player_restore_confirm:";

    private final AdminService adminService;
    private final AdminPlayerFormatter formatter;

    AdminPlayerHandler(AdminService adminService, AdminPlayerFormatter formatter) {
        this.adminService = adminService;
        this.formatter = formatter;
    }

    void showMenu(ButtonInteractionEvent event) {
        event.replyEmbeds(formatter.playerManagementMenu())
                .setComponents(playerManagementRows())
                .setEphemeral(true)
                .queue();
    }

    private List<ActionRow> playerManagementRows() {
        return List.of(ActionRow.of(
                Button.secondary("admin:button:player_list", "Вывести всех зарегистрированных игроков"),
                Button.secondary("admin:button:player_info", "Посмотреть статистику игрока"),
                Button.danger("admin:button:player_remove", "Удалить игрока из сезона"),
                Button.success("admin:button:player_restore", "Вернуть игрока в сезон")
        ));
    }

    void openPlayerSelect(ButtonInteractionEvent event) {
        EntitySelectMenu playerSelect = EntitySelectMenu.create(
                        PLAYER_SELECT_ID,
                        EntitySelectMenu.SelectTarget.USER
                )
                .setPlaceholder("Выберите Discord-пользователя")
                .build();
        event.reply("Выберите игрока текущего ACTIVE сезона.")
                .setComponents(ActionRow.of(playerSelect))
                .setEphemeral(true)
                .queue();
    }

    void showSelectedPlayer(EntitySelectInteractionEvent event) {
        if (event.getMentions().getUsers().isEmpty()) {
            throw new IllegalArgumentException("Discord-пользователь не выбран.");
        }
        User user = event.getMentions().getUsers().get(0);
        AdminPlayerDto player = adminService.getPlayerInfo(user.getIdLong());
        event.replyEmbeds(formatter.playerInfo(player)).setEphemeral(true).queue();
    }

    void openPlayerRemovalSelect(ButtonInteractionEvent event) {
        SeasonDto season = adminService.getSeasonInfo(null);
        EntitySelectMenu select = EntitySelectMenu.create(
                        PLAYER_REMOVE_SELECT_PREFIX + season.id(), EntitySelectMenu.SelectTarget.USER)
                .setPlaceholder("Выберите игрока для удаления").build();
        event.reply("Выберите игрока для удаления из сезона #" + season.seasonNumber() + ".")
                .setComponents(ActionRow.of(select)).setEphemeral(true).queue();
    }

    void showPlayerRemovalConfirmation(EntitySelectInteractionEvent event) {
        if (event.getMentions().getUsers().isEmpty()) {
            throw new IllegalArgumentException("Discord-пользователь не выбран.");
        }
        long seasonId = parsePositiveLong(
                event.getComponentId().substring(PLAYER_REMOVE_SELECT_PREFIX.length()), "ID сезона");
        PlayerProfileDto player = adminService.getPlayerRemovalPreview(
                event.getMentions().getUsers().get(0).getIdLong());
        if (player.season().id() != seasonId) {
            throw new BusinessException("Сезон изменился. Откройте удаление игрока заново через `/admin`.");
        }
        if (player.removed()) {
            throw new BusinessException("Игрок уже удалён из текущего сезона.");
        }
        event.replyEmbeds(formatter.playerRemovalConfirmation(player))
                .setComponents(ActionRow.of(
                        Button.danger(PLAYER_REMOVE_CONFIRM_PREFIX + seasonId + ":" + player.discordId(),
                                "Подтвердить удаление"),
                        Button.secondary("admin:button:player_remove_cancel", "Отмена")))
                .setEphemeral(true).queue();
    }

    void removePlayer(ButtonInteractionEvent event) {
        String[] ids = event.getComponentId().substring(PLAYER_REMOVE_CONFIRM_PREFIX.length()).split(":");
        if (ids.length != 2) {
            throw new IllegalArgumentException("Кнопка устарела. Откройте `/admin` заново.");
        }
        long seasonId = parsePositiveLong(ids[0], "ID сезона");
        long discordId = parsePositiveLong(ids[1], "Discord ID");
        adminService.removePlayerFromSeason(seasonId, discordId, event.getUser().getIdLong());
        event.editMessage("Игрок <@%d> удалён из сезона. Матчи и рейтинг соперников сохранены."
                        .formatted(discordId))
                .setEmbeds(List.of()).setComponents(List.of()).queue();
    }

    void openPlayerRestorationSelect(ButtonInteractionEvent event) {
        SeasonDto season = adminService.getSeasonInfo(null);
        EntitySelectMenu select = EntitySelectMenu.create(
                        PLAYER_RESTORE_SELECT_PREFIX + season.id(), EntitySelectMenu.SelectTarget.USER)
                .setPlaceholder("Выберите удалённого игрока").build();
        event.reply("Выберите игрока для возвращения в сезон #" + season.seasonNumber() + ".")
                .setComponents(ActionRow.of(select)).setEphemeral(true).queue();
    }

    void showPlayerRestorationConfirmation(EntitySelectInteractionEvent event) {
        if (event.getMentions().getUsers().isEmpty()) {
            throw new IllegalArgumentException("Discord-пользователь не выбран.");
        }
        long seasonId = parsePositiveLong(
                event.getComponentId().substring(PLAYER_RESTORE_SELECT_PREFIX.length()), "ID сезона");
        PlayerProfileDto player = adminService.getPlayerRestorationPreview(
                event.getMentions().getUsers().get(0).getIdLong());
        if (player.season().id() != seasonId) {
            throw new BusinessException("Сезон изменился. Откройте восстановление игрока заново через `/admin`.");
        }
        if (!player.removed()) {
            throw new BusinessException("Игрок уже участвует в текущем сезоне.");
        }
        event.replyEmbeds(formatter.playerRestorationConfirmation(player))
                .setComponents(ActionRow.of(
                        Button.success(PLAYER_RESTORE_CONFIRM_PREFIX + seasonId + ":" + player.discordId(),
                                "Подтвердить восстановление"),
                        Button.secondary("admin:button:player_restore_cancel", "Отмена")))
                .setEphemeral(true).queue();
    }

    void restorePlayer(ButtonInteractionEvent event) {
        String[] ids = event.getComponentId().substring(PLAYER_RESTORE_CONFIRM_PREFIX.length()).split(":");
        if (ids.length != 2) {
            throw new IllegalArgumentException("Кнопка устарела. Откройте `/admin` заново.");
        }
        long seasonId = parsePositiveLong(ids[0], "ID сезона");
        long discordId = parsePositiveLong(ids[1], "Discord ID");
        adminService.restorePlayerToSeason(seasonId, discordId);
        log.info("ADMIN ACTION SUCCESS: {} restored player {} to season {}",
                event.getUser().getIdLong(), discordId, seasonId);
        event.editMessage("Игрок <@%d> возвращён в сезон. Рейтинг, число игр и история матчей сохранены."
                        .formatted(discordId))
                .setEmbeds(List.of()).setComponents(List.of()).queue();
    }

    void showRegisteredPlayers(IReplyCallback event) {
        List<String> chunks = formatter.registeredPlayers(adminService.getAllRegisteredPlayers());
        replyMessageChunks(event, chunks, true);
    }
}
