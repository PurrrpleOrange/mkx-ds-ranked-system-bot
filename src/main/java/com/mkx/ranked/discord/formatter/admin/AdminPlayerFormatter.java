package com.mkx.ranked.discord.formatter.admin;

import com.mkx.ranked.discord.formatter.common.DiscordTableFormatter;

import com.mkx.ranked.model.dto.PlayerProfileDto;
import com.mkx.ranked.model.dto.AdminPlayerDto;
import com.mkx.ranked.model.dto.AdminRegisteredPlayerDto;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Component;
import java.awt.Color;
import java.util.List;

@Component
public class AdminPlayerFormatter {

    private static final Color INFORMATION_COLOR = new Color(0, 255, 200);
    private static final int DISCORD_MESSAGE_CHUNK_SIZE = 1900;

    public MessageEmbed playerManagementMenu() {
        return new EmbedBuilder()
                .setTitle("Управление игроками")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **Вывести всех зарегистрированных игроков** — показать всех участников ACTIVE сезона, включая игроков без матчей.
                        **Посмотреть статистику игрока** — выбрать Discord-пользователя и показать профиль текущего ACTIVE сезона: рейтинг, игры, место и дивизион.
                        **Удалить игрока из сезона** — исключить игрока с подтверждением. Матчи и рейтинг соперников сохраняются.
                        **Вернуть игрока в сезон** — восстановить удалённого игрока с сохранёнными рейтингом и матчами.
                        """)
                .build();
    }

    public MessageEmbed playerInfo(AdminPlayerDto player) {
        String rank = player.removedBy() != null ? "Не участвует" : player.rank() == null ? "Без ранга" : "#" + player.rank();
        return new EmbedBuilder()
                .setTitle("Игрок " + player.displayName())
                .setDescription(player.removedBy() == null ? null
                        : "Удалён из текущего сезона пользователем <@%d>.".formatted(player.removedBy()))
                .setColor(INFORMATION_COLOR)
                .addField("Internal player ID", String.valueOf(player.playerId()), true)
                .addField("Сезон", "#" + player.seasonNumber(), true)
                .addField("Discord", "%s (<@%d>)".formatted(player.discordUsername(), player.discordId()), false)
                .addField("Discord ID", String.valueOf(player.discordId()), true)
                .addField("Рейтинг", String.valueOf(player.rating()), true)
                .addField("Игр", String.valueOf(player.gamesPlayed()), true)
                .addField("Место", rank, true)
                .addField("Дивизион", player.tierEmoji() + " " + player.tierName(), true)
                .build();
    }

    public MessageEmbed playerRestorationConfirmation(PlayerProfileDto player) {
        return new EmbedBuilder()
                .setTitle("Возвращение игрока в сезон")
                .setColor(Color.GREEN)
                .setDescription("""
                        Вернуть **%s** (<@%d>) в сезон **#%d — %s**?

                        **Сохранённый MMR:** %d
                        **Сыграно игр:** %d
                        Игрок снова сможет вносить и подтверждать результаты, изменять профиль
                        и участвовать в рейтинге. Матчи и очки всех игроков сохранятся.
                        """.formatted(player.displayName(), player.discordId(),
                        player.season().seasonNumber(), player.season().name(), player.rating(), player.gamesPlayed()))
                .build();
    }

    public MessageEmbed playerRemovalConfirmation(PlayerProfileDto player) {
        return new EmbedBuilder()
                .setTitle("Удаление игрока из сезона")
                .setColor(Color.ORANGE)
                .setDescription("""
                        Удалить **%s** (<@%d>) из сезона **#%d — %s**?

                        Игрок исчезнет из рейтинга и списка участников и больше не сможет участвовать
                        или повторно зарегистрироваться в этом сезоне. Просмотр статистики останется доступен.
                        Все сыгранные матчи, очки рейтинга и число игр соперников сохранятся.
                        """.formatted(player.displayName(), player.discordId(),
                        player.season().seasonNumber(), player.season().name()))
                .build();
    }

    public List<String> registeredPlayers(List<AdminRegisteredPlayerDto> players) {
        if (players.isEmpty()) {
            return List.of("""
                    **ЗАРЕГИСТРИРОВАННЫЕ ИГРОКИ ACTIVE-СЕЗОНА**

                    Всего: **0**

                    В текущем сезоне пока никто не зарегистрирован.
                    """);
        }

        List<List<String>> rows = players.stream()
                .map(player -> List.of(
                        String.valueOf(player.seasonPlayerId()),
                        player.displayName(),
                        "@" + player.discordUsername(),
                        String.valueOf(player.rating()),
                        String.valueOf(player.gamesPlayed())
                ))
                .toList();
        List<DiscordTableFormatter.Column> columns = List.of(
                DiscordTableFormatter.Column.right("ID"),
                DiscordTableFormatter.Column.left("НИК"),
                DiscordTableFormatter.Column.left("DISCORD"),
                DiscordTableFormatter.Column.right("MMR"),
                DiscordTableFormatter.Column.right("ИГРЫ")
        );
        return DiscordTableFormatter.render(
                "ЗАРЕГИСТРИРОВАННЫЕ ИГРОКИ ACTIVE-СЕЗОНА",
                "Всего: **" + players.size() + "**",
                columns,
                rows,
                DISCORD_MESSAGE_CHUNK_SIZE
        );
    }
}
