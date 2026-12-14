package com.mkx.ranked.discord.listeners.ranked;

import com.mkx.ranked.discord.formatter.ranked.RankedMessageFormatter;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.MatchHistoryEntryDto;
import com.mkx.ranked.service.leaderboard.LeaderboardService;
import com.mkx.ranked.service.match.MatchQueryService;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.EntitySelectMenu;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.EntitySelectInteractionEvent;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import org.springframework.stereotype.Component;

import java.util.List;

import static com.mkx.ranked.discord.listeners.common.InteractionReplies.replyMessageChunks;

@Component
class RankedStatisticsHandler {

    private final LeaderboardService leaderboardService;
    private final MatchQueryService matchQueries;
    private final RankedMessageFormatter formatter;

    RankedStatisticsHandler(LeaderboardService leaderboardService, MatchQueryService matchQueries,
                            RankedMessageFormatter formatter) {
        this.leaderboardService = leaderboardService;
        this.matchQueries = matchQueries;
        this.formatter = formatter;
    }

    void openMatchHistoryMenu(ButtonInteractionEvent event) {
        event.reply("Какую историю матчей показать?")
                .setComponents(ActionRow.of(
                        Button.primary("btn:history:self", "Моя история"),
                        Button.secondary("btn:history:player", "История игрока")
                ))
                .setEphemeral(true)
                .queue();
    }

    void showOwnMatchHistory(ButtonInteractionEvent event) {
        showMatchHistory(
                event,
                event.getUser().getIdLong(),
                "У вас пока нет сыгранных матчей в текущем сезоне."
        );
    }

    void openHistoryPlayerSelect(ButtonInteractionEvent event) {
        EntitySelectMenu playerSelect = EntitySelectMenu.create(
                        "select:history_player",
                        EntitySelectMenu.SelectTarget.USER
                )
                .setPlaceholder("Выберите игрока")
                .build();

        event.reply("Выберите игрока, историю которого хотите посмотреть.")
                .setComponents(ActionRow.of(playerSelect))
                .setEphemeral(true)
                .queue();
    }

    void showSelectedPlayerMatchHistory(EntitySelectInteractionEvent event) {
        if (event.getMentions().getUsers().isEmpty()) {
            event.reply("Игрок не выбран. Откройте выбор истории заново.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        User selectedPlayer = event.getMentions().getUsers().get(0);
        showMatchHistory(
                event,
                selectedPlayer.getIdLong(),
                "У выбранного игрока пока нет сыгранных матчей в текущем сезоне."
        );
    }

    private void showMatchHistory(IReplyCallback event, long discordId, String emptyMessage) {
        List<MatchHistoryEntryDto> history = matchQueries.getFullMatchHistory(discordId);
        if (history.isEmpty()) {
            event.reply(emptyMessage)
                    .setEphemeral(true)
                    .queue();
            return;
        }
        replyMessageChunks(event, formatter.matchHistory(history), true);
    }

    void handleLeaderboard(ButtonInteractionEvent event) {
        List<LeaderboardEntryDto> leaderboard = leaderboardService.getFullLeaderboardForActiveSeason();
        if (leaderboard.isEmpty()) {
            event.reply("Таблица лидеров пока пуста.").setEphemeral(true).queue();
            return;
        }
        replyMessageChunks(event, formatter.leaderboard(leaderboard), true);
    }
}
