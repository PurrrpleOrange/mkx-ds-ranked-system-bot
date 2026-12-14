package com.mkx.ranked.discord.listeners.admin;

import com.mkx.ranked.discord.formatter.admin.AdminSeasonFormatter;
import com.mkx.ranked.model.dto.AdminSeasonStatisticsDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.service.admin.AdminService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.modals.Modal;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

import static com.mkx.ranked.discord.listeners.common.InteractionInputs.numericInput;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.optionalModalValue;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.parseDateTime;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.parsePositiveInt;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.parsePositiveLong;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.requireModalValue;
import static com.mkx.ranked.discord.listeners.common.InteractionReplies.replyEmbedList;

@Component
class AdminSeasonHandler {

    private final AdminService adminService;
    private final AdminSeasonFormatter formatter;

    AdminSeasonHandler(AdminService adminService, AdminSeasonFormatter formatter) {
        this.adminService = adminService;
        this.formatter = formatter;
    }

    void showMenu(ButtonInteractionEvent event) {
        event.replyEmbeds(formatter.seasonManagementMenu())
                .setComponents(seasonManagementRows())
                .setEphemeral(true)
                .queue();
    }

    private List<ActionRow> seasonManagementRows() {
        return List.of(
                ActionRow.of(
                        Button.secondary("admin:button:season_list", "Список сезонов"),
                        Button.primary("admin:button:season_create", "Создать сезон"),
                        Button.success("admin:button:season_activate", "Активировать сезон"),
                        Button.danger("admin:button:season_finish", "Завершить сезон"),
                        Button.secondary("admin:button:season_statistics", "Посмотреть статистику сезона")
                ),
                ActionRow.of(
                        Button.secondary("admin:button:season_update", "Изменить информацию о сезоне")
                )
        );
    }

    Modal seasonCreateModal() {
        TextInput seasonNumber = numericInput("season_number", "Например: 4", 10);
        TextInput name = TextInput.create("season_name", TextInputStyle.SHORT)
                .setPlaceholder("Например: Winter Clash")
                .setRequired(true)
                .setRequiredRange(1, 100)
                .build();
        TextInput plannedEnd = TextInput.create("planned_end", TextInputStyle.SHORT)
                .setPlaceholder("Например: 2026-12-01T20:00")
                .setRequired(false)
                .setMaxLength(32)
                .build();

        return Modal.create("admin:modal:season_create", "Создание сезона")
                .addComponents(
                        Label.of("Номер сезона", seasonNumber),
                        Label.of("Название", name),
                        Label.of("Плановое окончание (необязательно)", plannedEnd)
                )
                .build();
    }

    Modal seasonActivateModal() {
        TextInput number = numericInput("season_number", "Например: 9", 10);
        return Modal.create("admin:modal:season_activate", "Активация сезона")
                .addComponents(Label.of("Номер сезона", number))
                .build();
    }

    Modal seasonInfoModal() {
        TextInput seasonId = TextInput.create("season_id", TextInputStyle.SHORT)
                .setPlaceholder("Внутренний ID из списка сезонов")
                .setRequired(false)
                .setMaxLength(20)
                .build();
        TextInput number = TextInput.create("season_number", TextInputStyle.SHORT)
                .setPlaceholder("Номер сезона; оба поля пустые — ACTIVE")
                .setRequired(false)
                .setMaxLength(10)
                .build();
        return Modal.create("admin:modal:season_info", "Информация о сезоне")
                .addComponents(
                        Label.of("ID сезона (необязательно)", seasonId),
                        Label.of("Номер сезона (необязательно)", number)
                )
                .build();
    }

    private Modal seasonUpdateModal(SeasonDto season) {
        TextInput seasonNumber = TextInput.create("season_number", TextInputStyle.SHORT)
                .setValue(String.valueOf(season.seasonNumber()))
                .setRequired(true)
                .setRequiredRange(1, 10)
                .build();
        TextInput name = TextInput.create("season_name", TextInputStyle.SHORT)
                .setValue(season.name())
                .setRequired(true)
                .setRequiredRange(1, 100)
                .build();
        var plannedEndBuilder = TextInput.create("planned_end", TextInputStyle.SHORT)
                .setPlaceholder("Например: 2026-12-01T20:00")
                .setRequired(false)
                .setMaxLength(32);
        if (season.plannedEndDate() != null) {
            plannedEndBuilder.setValue(season.plannedEndDate().toString());
        }

        return Modal.create("admin:modal:season_update", "Изменение ACTIVE сезона")
                .addComponents(
                        Label.of("Номер сезона", seasonNumber),
                        Label.of("Название", name),
                        Label.of("Плановое окончание (пусто — убрать)", plannedEndBuilder.build())
                )
                .build();
    }

    Modal seasonStatisticsModal() {
        TextInput seasonId = TextInput.create("season_id", TextInputStyle.SHORT)
                .setPlaceholder("Внутренний ID из списка сезонов")
                .setRequired(false)
                .setMaxLength(20)
                .build();
        TextInput number = TextInput.create("season_number", TextInputStyle.SHORT)
                .setPlaceholder("Либо номер завершённого сезона")
                .setRequired(false)
                .setMaxLength(10)
                .build();
        return Modal.create("admin:modal:season_statistics", "Статистика предыдущего сезона")
                .addComponents(
                        Label.of("ID сезона (необязательно)", seasonId),
                        Label.of("Номер сезона (необязательно)", number)
                )
                .build();
    }

    void createSeason(ModalInteractionEvent event) {
        int seasonNumber = parsePositiveInt(requireModalValue(event, "season_number"), "Номер сезона");
        String name = requireModalValue(event, "season_name");
        String plannedEndValue = optionalModalValue(event, "planned_end");
        LocalDateTime plannedEnd = plannedEndValue == null ? null : parseDateTime(plannedEndValue);
        SeasonDto season = adminService.createSeason(seasonNumber, name, plannedEnd);
        event.replyEmbeds(formatter.seasonInfo(season)).setEphemeral(true).queue();
    }

    void activateSeason(ModalInteractionEvent event) {
        int seasonNumber = parsePositiveInt(requireModalValue(event, "season_number"), "Номер сезона");
        SeasonDto season = adminService.activateSeason(seasonNumber, event.getChannel().getIdLong());
        event.reply("Сезон #%d активирован. Объявление будет опубликовано в этом канале."
                        .formatted(season.seasonNumber()))
                .setEphemeral(true)
                .queue();
    }

    void finishSeason(IReplyCallback event) {
        SeasonDto season = adminService.finishActiveSeason();
        event.replyEmbeds(formatter.seasonFinishedAnnouncement(season)).setEphemeral(false).queue();
    }

    void showSeasonInfo(ModalInteractionEvent event) {
        String idValue = optionalModalValue(event, "season_id");
        String numberValue = optionalModalValue(event, "season_number");
        if (idValue != null && numberValue != null) {
            throw new IllegalArgumentException("Укажите либо ID сезона, либо номер, но не оба значения.");
        }

        SeasonDto season;
        if (idValue != null) {
            season = adminService.getSeasonInfoById(parsePositiveLong(idValue, "ID сезона"));
        } else {
            Integer seasonNumber = numberValue == null
                    ? null
                    : parsePositiveInt(numberValue, "Номер сезона");
            season = adminService.getSeasonInfo(seasonNumber);
        }
        event.replyEmbeds(formatter.seasonInfo(season)).setEphemeral(true).queue();
    }

    void showSeasonList(IReplyCallback event) {
        replyEmbedList(event, formatter.seasonList(adminService.getAllSeasons()), true);
    }

    void openSeasonUpdateModal(ButtonInteractionEvent event) {
        SeasonDto season = adminService.getSeasonInfo(null);
        event.replyModal(seasonUpdateModal(season)).queue();
    }

    void updateSeasonInfo(ModalInteractionEvent event) {
        int seasonNumber = parsePositiveInt(requireModalValue(event, "season_number"), "Номер сезона");
        String name = requireModalValue(event, "season_name");
        String plannedEndValue = optionalModalValue(event, "planned_end");
        LocalDateTime plannedEnd = plannedEndValue == null ? null : parseDateTime(plannedEndValue);
        SeasonDto season = adminService.updateActiveSeasonInfo(seasonNumber, name, plannedEnd);
        event.replyEmbeds(formatter.seasonInfo(season)).setEphemeral(true).queue();
    }

    void updatePlannedEndDate(ModalInteractionEvent event) {
        LocalDateTime plannedEnd = parseDateTime(requireModalValue(event, "planned_end"));
        SeasonDto season = adminService.updateActiveSeasonPlannedEndDate(plannedEnd);
        event.replyEmbeds(formatter.seasonInfo(season)).setEphemeral(true).queue();
    }

    void showPreviousSeasonStatistics(ModalInteractionEvent event) {
        String idValue = optionalModalValue(event, "season_id");
        String numberValue = optionalModalValue(event, "season_number");
        if (idValue == null && numberValue == null) {
            throw new IllegalArgumentException("Укажите ID или номер завершённого сезона.");
        }
        if (idValue != null && numberValue != null) {
            throw new IllegalArgumentException("Укажите либо ID сезона, либо номер, но не оба значения.");
        }

        AdminSeasonStatisticsDto statistics = idValue != null
                ? adminService.getPreviousSeasonStatisticsById(parsePositiveLong(idValue, "ID сезона"))
                : adminService.getPreviousSeasonStatisticsByNumber(
                        parsePositiveInt(numberValue, "Номер сезона")
                );
        event.replyEmbeds(formatter.previousSeasonStatistics(statistics))
                .setEphemeral(true)
                .queue();
    }
}
