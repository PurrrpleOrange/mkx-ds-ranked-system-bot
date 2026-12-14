package com.mkx.ranked.discord.listeners.admin;

import com.mkx.ranked.discord.formatter.admin.AdminMatchFormatter;
import com.mkx.ranked.model.dto.AdminMatchDto;
import com.mkx.ranked.service.admin.AdminService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.modals.Modal;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.mkx.ranked.discord.listeners.common.InteractionInputs.numericInput;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.parsePositiveLong;
import static com.mkx.ranked.discord.listeners.common.InteractionInputs.requireModalValue;

@Component
class AdminMatchHandler {

    private final AdminService adminService;
    private final AdminMatchFormatter formatter;

    AdminMatchHandler(AdminService adminService, AdminMatchFormatter formatter) {
        this.adminService = adminService;
        this.formatter = formatter;
    }

    void showMenu(ButtonInteractionEvent event) {
        event.replyEmbeds(formatter.matchManagementMenu())
                .setComponents(matchManagementRows())
                .setEphemeral(true)
                .queue();
    }

    private List<ActionRow> matchManagementRows() {
        return List.of(ActionRow.of(
                Button.danger("admin:button:match_delete", "Удалить матч")
        ));
    }

    Modal matchModal(String operation) {
        TextInput matchId = numericInput("match_id", "Например: 501", 20);
        boolean delete = "delete".equals(operation);
        return Modal.create(
                        "admin:modal:match_" + operation,
                        delete ? "Откат и удаление матча" : "Информация о матче"
                )
                .addComponents(Label.of("ID матча", matchId))
                .build();
    }

    void showMatchInfo(ModalInteractionEvent event) {
        long matchId = parsePositiveLong(requireModalValue(event, "match_id"), "ID матча");
        AdminMatchDto match = adminService.getMatchInfo(matchId);
        event.replyEmbeds(formatter.matchInfo(match)).setEphemeral(true).queue();
    }

    void deleteMatch(ModalInteractionEvent event) {
        long matchId = parsePositiveLong(requireModalValue(event, "match_id"), "ID матча");
        AdminMatchDto match = adminService.getMatchInfo(matchId);
        adminService.deleteMatch(matchId);
        event.reply("Матч #%d (%s %d:%d %s) удалён, рейтинг и gamesPlayed восстановлены."
                        .formatted(
                                match.matchId(),
                                match.winnerDisplayName(),
                                match.winnerScore(),
                                match.loserScore(),
                                match.loserDisplayName()
                        ))
                .setEphemeral(true)
                .queue();
    }
}
