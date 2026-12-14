package com.mkx.ranked.discord.formatter.admin;

import com.mkx.ranked.discord.formatter.common.DiscordTableFormatter;

import com.mkx.ranked.model.dto.AdminSeasonStatisticsDto;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.SeasonDto;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Component;
import java.awt.Color;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Component
public class AdminSeasonFormatter {

    private static final Color INFORMATION_COLOR = new Color(0, 255, 200);
    private static final int EMBED_DESCRIPTION_LIMIT = 3800;

    public MessageEmbed seasonManagementMenu() {
        return new EmbedBuilder()
                .setTitle("Управление сезонами")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **Список сезонов** — номера, ID и статусы всех сезонов.
                        **Создать сезон** — задать номер и создать новый сезон в статусе CREATED.
                        **Активировать сезон** — выполнить CREATED → ACTIVE и опубликовать объявление.
                        **Завершить сезон** — завершить ACTIVE сезон, сохранить места и опубликовать объявление.
                        **Посмотреть статистику сезона** — результаты завершённого сезона по ID или номеру.
                        **Изменить информацию о сезоне** — изменить номер, название и плановую дату окончания ACTIVE сезона.
                        """)
                .build();
    }

    public MessageEmbed seasonInfo(SeasonDto season) {
        return new EmbedBuilder()
                .setTitle("Сезон #" + season.seasonNumber() + " — " + season.name())
                .setColor(INFORMATION_COLOR)
                .addField("ID", String.valueOf(season.id()), true)
                .addField("Статус", season.status().name(), true)
                .addField("Начало", formatDiscordTimestamp(season.startDate()), false)
                .addField("Плановое окончание", formatDiscordTimestamp(season.plannedEndDate()), false)
                .addField("Фактическое окончание", formatDiscordTimestamp(season.endDate()), false)
                .build();
    }

    public MessageEmbed seasonActivatedAnnouncement(SeasonDto season) {
        return new EmbedBuilder()
                .setTitle("Новый рейтинговый сезон начался!")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **Сезон #%d — %s** теперь активен.

                        Регистрация выполняется заново для каждого сезона. Откройте `/ranked`, зарегистрируйте игровой ник и присоединяйтесь к матчам.

                        **Плановое окончание:** %s
                        """.formatted(
                        season.seasonNumber(),
                        season.name(),
                        formatDiscordTimestamp(season.plannedEndDate())
                ))
                .setFooter("Удачи в новом рейтинговом сезоне! · ID сезона " + season.id())
                .build();
    }

    public MessageEmbed seasonFinishedAnnouncement(SeasonDto season) {
        return new EmbedBuilder()
                .setTitle("Рейтинговый сезон завершён")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **Сезон #%d — %s** завершён.

                        Итоговые места участников сохранены. Регистрация матчей этого сезона закрыта — ожидайте объявления о начале следующего сезона.

                        **Дата завершения:** %s
                        """.formatted(
                        season.seasonNumber(),
                        season.name(),
                        formatDiscordTimestamp(season.endDate())
                ))
                .build();
    }

    public MessageEmbed previousSeasonStatistics(AdminSeasonStatisticsDto statistics) {
        SeasonDto season = statistics.season();
        String top;
        if (statistics.topPlayers().isEmpty()) {
            top = "В сезоне не было игроков со сыгранными матчами.";
        } else {
            top = leaderboardTable(null, null, statistics.topPlayers(), EMBED_DESCRIPTION_LIMIT).get(0);
        }

        return new EmbedBuilder()
                .setTitle("Статистика сезона #" + season.seasonNumber())
                .setColor(INFORMATION_COLOR)
                .setDescription("**%s**\n\n**Топ-10 сезона**\n%s".formatted(season.name(), top))
                .addField("ID", String.valueOf(season.id()), true)
                .addField("Игроков", String.valueOf(statistics.playerCount()), true)
                .addField("Матчей", String.valueOf(statistics.matchCount()), true)
                .addField("Средний рейтинг", String.valueOf(statistics.averageRating()), true)
                .addField("Начало", formatDiscordTimestamp(season.startDate()), false)
                .addField("Окончание", formatDiscordTimestamp(season.endDate()), false)
                .build();
    }

    public List<MessageEmbed> seasonList(List<SeasonDto> seasons) {
        List<String> descriptions;
        if (seasons.isEmpty()) {
            descriptions = List.of("Сезоны пока не созданы.");
        } else {
            List<DiscordTableFormatter.Column> columns = List.of(
                    DiscordTableFormatter.Column.right("ID"),
                    DiscordTableFormatter.Column.right("№"),
                    DiscordTableFormatter.Column.left("СТАТУС"),
                    DiscordTableFormatter.Column.left("НАЗВАНИЕ")
            );
            List<List<String>> rows = seasons.stream()
                    .map(season -> List.of(
                            String.valueOf(season.id()),
                            String.valueOf(season.seasonNumber()),
                            season.status().name(),
                            season.name()
                    ))
                    .toList();
            descriptions = DiscordTableFormatter.render(
                    null,
                    null,
                    columns,
                    rows,
                    EMBED_DESCRIPTION_LIMIT
            );
        }

        List<MessageEmbed> embeds = new ArrayList<>();
        for (int i = 0; i < descriptions.size(); i++) {
            String title = descriptions.size() == 1
                    ? "Все рейтинговые сезоны"
                    : "Все рейтинговые сезоны — %d/%d".formatted(i + 1, descriptions.size());
            embeds.add(new EmbedBuilder()
                    .setTitle(title)
                    .setColor(INFORMATION_COLOR)
                    .setDescription(descriptions.get(i))
                    .build());
        }
        return embeds;
    }

    private List<String> leaderboardTable(
            String heading,
            String intro,
            List<LeaderboardEntryDto> players,
            int maxLength
    ) {
        List<DiscordTableFormatter.Column> columns = List.of(
                DiscordTableFormatter.Column.right("#"),
                DiscordTableFormatter.Column.left("НИК"),
                DiscordTableFormatter.Column.right("MMR"),
                DiscordTableFormatter.Column.right("ИГРЫ"),
                DiscordTableFormatter.Column.left("ДИВИЗИОН")
        );
        List<List<String>> rows = players.stream()
                .map(player -> List.of(
                        String.valueOf(player.rank()),
                        player.displayName(),
                        String.valueOf(player.rating()),
                        String.valueOf(player.gamesPlayed()),
                        player.tierName()
                ))
                .toList();
        return DiscordTableFormatter.render(heading, intro, columns, rows, maxLength);
    }

    private String formatDiscordTimestamp(LocalDateTime dateTime) {
        if (dateTime == null) {
            return "не указано";
        }
        long epochSecond = dateTime.atZone(ZoneId.systemDefault()).toEpochSecond();
        return "<t:" + epochSecond + ":F> (<t:" + epochSecond + ":R>)";
    }
}
