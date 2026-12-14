package com.mkx.ranked.discord.listeners.ranked;

import com.mkx.ranked.discord.formatter.ranked.RankedMatchFormatter;
import com.mkx.ranked.model.dto.MatchReportPreviewDto;
import com.mkx.ranked.service.match.MatchQueryService;
import com.mkx.ranked.service.player.PlayerService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class RankedMatchReportHandler {

    private static final Logger log = LoggerFactory.getLogger(RankedMatchReportHandler.class);
    private final PlayerService playerService;
    private final MatchQueryService matchQueries;
    private final RankedMatchFormatter formatter;

    RankedMatchReportHandler(PlayerService playerService, MatchQueryService matchQueries,
                             RankedMatchFormatter formatter) {
        this.playerService = playerService;
        this.matchQueries = matchQueries;
        this.formatter = formatter;
    }

    void handleOpponentSelection(EntitySelectInteractionEvent event) {
        if (event.getMentions().getUsers().isEmpty()) {
            event.reply("Соперник не выбран. Откройте форму матча заново.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        User opponent = event.getMentions().getUsers().get(0);
        playerService.requireParticipationAllowed(event.getUser().getIdLong());
        playerService.requireParticipationAllowed(opponent.getIdLong());

        TextInput myScoreInput = TextInput.create("my_score_input", TextInputStyle.SHORT)
                .setPlaceholder("Например: 5")
                .setRequired(true)
                .setRequiredRange(1, 1)
                .build();

        TextInput oppScoreInput = TextInput.create("opponent_score_input", TextInputStyle.SHORT)
                .setPlaceholder("Например: 2")
                .setRequired(true)
                .setRequiredRange(1, 1)
                .build();

        Modal modal = Modal.create("modal:report_match:" + opponent.getId(), "Счет против " + opponent.getName())
                .addComponents(
                        Label.of("Ваши победы (0 - 5)", myScoreInput),
                        Label.of("Победы соперника (0 - 5)", oppScoreInput)
                )
                .build();

        event.replyModal(modal).queue();
    }

    void handleReportMatchButton(ButtonInteractionEvent event) {
        playerService.requireParticipationAllowed(event.getUser().getIdLong());
        EntitySelectMenu opponentSelect =
                EntitySelectMenu.create("select:opponent_report", EntitySelectMenu.SelectTarget.USER)
                        .setPlaceholder("Выберите соперника")
                        .build();

        event.reply("С кем был сыгран матч?")
                .setComponents(ActionRow.of(opponentSelect))
                .setEphemeral(true)
                .queue();
    }

    void submitMatchReport(ModalInteractionEvent event) {
        String modalId = event.getModalId();
        if (!modalId.startsWith("modal:report_match:")) {
            return;
        }

        Long opponentDiscordId = parseOpponentId(modalId);
        if (opponentDiscordId == null) {
            event.reply("Ошибка системы: неверный формат формы.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        ModalMapping myScoreMapping = event.getValue("my_score_input");
        ModalMapping opponentScoreMapping = event.getValue("opponent_score_input");
        if (myScoreMapping == null || opponentScoreMapping == null) {
            event.reply("Не все поля формы были заполнены.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        int myScore;
        int opponentScore;
        try {
            myScore = Integer.parseInt(myScoreMapping.getAsString().trim());
            opponentScore = Integer.parseInt(opponentScoreMapping.getAsString().trim());
        } catch (NumberFormatException e) {
            event.reply("Счет должен быть указан целыми числами.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        long reporterDiscordId = event.getUser().getIdLong();
        MatchReportPreviewDto preview = matchQueries.prepareMatchReport(
                reporterDiscordId,
                opponentDiscordId,
                myScore,
                opponentScore
        );

        String confirmCustomId = "confirm_match:%d:%d:%d:%d".formatted(
                preview.reporterDiscordId(),
                preview.opponentDiscordId(),
                preview.reporterScore(),
                preview.opponentScore()
        );
        String rejectCustomId = "reject_match:%d:%d".formatted(
                preview.reporterDiscordId(),
                preview.opponentDiscordId()
        );

        event.replyEmbeds(formatter.matchReportConfirmation(preview))
                .setComponents(ActionRow.of(
                        Button.success(confirmCustomId, "Подтвердить"),
                        Button.danger(rejectCustomId, "Отклонить")
                ))
                .queue(
                        success -> log.info("MATCH REPORT: confirmation request sent for {} vs {}",
                                preview.reporterDiscordId(), preview.opponentDiscordId()),
                        error -> log.error("MATCH REPORT ERROR: failed to send confirmation", error)
                );
    }

    private Long parseOpponentId(String modalId) {
        String[] parts = modalId.split(":");
        if (parts.length != 3) {
            return null;
        }

        try {
            return Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
