package com.mkx.ranked.discord.listeners.ranked;

import com.mkx.ranked.discord.formatter.ranked.RankedMessageFormatter;
import com.mkx.ranked.model.dto.PlayerProfileDto;
import com.mkx.ranked.model.dto.RegistrationResultDto;
import com.mkx.ranked.service.player.PlayerService;
import com.mkx.ranked.service.player.RegistrationService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
class RankedProfileHandler {

    private final PlayerService playerService;
    private final RegistrationService registrationService;
    private final RankedMessageFormatter formatter;

    RankedProfileHandler(PlayerService playerService, RegistrationService registrationService,
                         RankedMessageFormatter formatter) {
        this.playerService = playerService;
        this.registrationService = registrationService;
        this.formatter = formatter;
    }

    void openRegistrationModal(SlashCommandInteractionEvent event) {
        TextInput nickInput = TextInput.create("input:reg_nickname", TextInputStyle.SHORT)
                .setPlaceholder("Ваш игровой ник")
                .setRequired(true)
                .setRequiredRange(2, 32)
                .build();

        Modal modal = Modal.create("modal:register_user", "Регистрация в MKX Ranked")
                .addComponents(Label.of("Игровой никнейм", nickInput))
                .build();

        event.replyModal(modal).queue();
    }

    void showRankedMenu(SlashCommandInteractionEvent event) {
        PlayerProfileDto profile = playerService.getProfile(event.getUser().getIdLong());

        event.replyEmbeds(formatter.rankedMenu(profile))
                .setComponents(rankedMenuRows(profile))
                .setEphemeral(true)
                .queue();
    }

    void openProfileEditModal(ButtonInteractionEvent event) {
        playerService.requireParticipationAllowed(event.getUser().getIdLong());
        PlayerProfileDto profile = playerService.getProfile(event.getUser().getIdLong());
        String currentDisplayName = profile.displayName();
        String initialValue = currentDisplayName.substring(
                0,
                Math.min(currentDisplayName.length(), 32)
        );
        TextInput nicknameInput = TextInput.create("input:profile_nickname", TextInputStyle.SHORT)
                .setValue(initialValue)
                .setRequired(true)
                .setRequiredRange(2, 32)
                .build();
        Modal modal = Modal.create("modal:edit_profile", "Изменение игрового профиля")
                .addComponents(Label.of("Новый игровой никнейм", nicknameInput))
                .build();

        event.replyModal(modal).queue();
    }

    void updateProfile(ModalInteractionEvent event) {
        ModalMapping nicknameMapping = event.getValue("input:profile_nickname");
        if (nicknameMapping == null) {
            event.reply("Не указан новый игровой ник.").setEphemeral(true).queue();
            return;
        }

        long discordId = event.getUser().getIdLong();
        registrationService.updateCurrentSeasonDisplayName(
                discordId,
                nicknameMapping.getAsString()
        );
        PlayerProfileDto profile = playerService.getProfile(discordId);
        event.replyEmbeds(formatter.rankedMenu(profile))
                .setComponents(rankedMenuRows(profile))
                .setEphemeral(true)
                .queue();
    }

    private List<ActionRow> rankedMenuRows(PlayerProfileDto profile) {
        if (profile.removed()) {
            return List.of(ActionRow.of(
                    Button.secondary("btn:match_history", "История матчей"),
                    Button.secondary("btn:leaderboard", "Топ игроков")
            ));
        }
        return List.of(ActionRow.of(
                Button.primary("btn:report_match", "Внести результат"),
                Button.secondary("btn:match_history", "История матчей"),
                Button.secondary("btn:leaderboard", "Топ игроков"),
                Button.secondary("btn:edit_profile", "Изменить профиль")
        ));
    }

    void register(ModalInteractionEvent event) {
        ModalMapping nicknameMapping = event.getValue("input:reg_nickname");
        if (nicknameMapping == null) {
            event.reply("Не указан игровой ник.").setEphemeral(true).queue();
            return;
        }

        String inputNickname = nicknameMapping.getAsString().trim();
        RegistrationResultDto result = registrationService.register(
                event.getUser().getIdLong(),
                event.getUser().getName(),
                inputNickname
        );
        event.replyEmbeds(formatter.registrationCompleted(result))
                .setEphemeral(true)
                .queue();
    }
}
