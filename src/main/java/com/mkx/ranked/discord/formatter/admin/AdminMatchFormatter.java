package com.mkx.ranked.discord.formatter.admin;

import com.mkx.ranked.model.dto.AdminMatchDto;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Component;
import java.awt.Color;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Component
public class AdminMatchFormatter {

    private static final Color INFORMATION_COLOR = new Color(0, 255, 200);

    public MessageEmbed matchManagementMenu() {
        return new EmbedBuilder()
                .setTitle("Управление матчами")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **Удалить матч** — безопасно откатить матч ACTIVE сезона по ID.

                        Операция восстановит rating и gamesPlayed обоих игроков, затем удалит запись матча. Матчи завершённых сезонов изменить нельзя.

                        ID матча игрок может узнать из своей истории матчей.
                        """)
                .build();
    }

    public MessageEmbed matchInfo(AdminMatchDto match) {
        return new EmbedBuilder()
                .setTitle("Матч #" + match.matchId())
                .setColor(INFORMATION_COLOR)
                .addField("Сезон", "#" + match.seasonNumber(), true)
                .addField("Счёт", match.winnerScore() + ":" + match.loserScore(), true)
                .addField(
                        "Победитель",
                        "%s (<@%d>)\nDiscord ID: `%d`\nDelta: `%+d`".formatted(
                                match.winnerDisplayName(),
                                match.winnerDiscordId(),
                                match.winnerDiscordId(),
                                match.deltaWinner()
                        ),
                        false
                )
                .addField(
                        "Проигравший",
                        "%s (<@%d>)\nDiscord ID: `%d`\nDelta: `%+d`".formatted(
                                match.loserDisplayName(),
                                match.loserDiscordId(),
                                match.loserDiscordId(),
                                match.deltaLoser()
                        ),
                        false
                )
                .addField("Создан", formatDiscordTimestamp(match.createdAt()), false)
                .build();
    }

    private String formatDiscordTimestamp(LocalDateTime dateTime) {
        if (dateTime == null) {
            return "не указано";
        }
        long epochSecond = dateTime.atZone(ZoneId.systemDefault()).toEpochSecond();
        return "<t:" + epochSecond + ":F> (<t:" + epochSecond + ":R>)";
    }
}
