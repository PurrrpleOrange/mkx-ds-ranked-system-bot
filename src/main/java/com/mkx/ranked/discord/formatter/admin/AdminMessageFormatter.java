package com.mkx.ranked.discord.formatter.admin;

import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Component;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

@Component
public class AdminMessageFormatter {

    private static final Color INFORMATION_COLOR = new Color(0, 255, 200);
    private static final int DISCORD_MESSAGE_CHUNK_SIZE = 1900;

    public MessageEmbed adminMenu() {
        return new EmbedBuilder()
                .setTitle("Панель администратора MKX Ranked")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        Выберите раздел административной панели.

                        **Опубликовать рейтинг** — отправить полный рейтинг в текущий канал.
                        **Управление сезонами** — lifecycle, список, статистика и даты.
                        **Управление матчами** — безопасный откат ошибочного матча.
                        **Управление игроками** — статистика игрока ACTIVE сезона.
                        """)
                .build();
    }

    public List<String> fullLeaderboard(int seasonNumber, List<LeaderboardEntryDto> players) {
        String heading = "\uD83C\uDFC6 **Актуальный рейтинг** " + seasonNumber + " **сезона**";
        if (players.isEmpty()) {
            return List.of(heading + "\n\nТаблица лидеров пока пуста.");
        }

        List<String> lines = players.stream()
                .map(player -> leaderboardLine(player, player.displayName()))
                .toList();
        return splitLeaderboard(heading, lines);
    }

    public List<String> leaderboardPublication(
            int seasonNumber,
            boolean finished,
            List<LeaderboardEntryDto> players
    ) {
        String title = (finished ? "Итоговые результаты сезона № " : "Текущий рейтинг сезона № ") + seasonNumber;
        String heading = "🏆 **" + title + "**";
        if (players.isEmpty()) {
            return List.of(heading + "\n\nТаблица лидеров пуста.");
        }

        List<String> lines = players.stream()
                .map(player -> leaderboardLine(player, MarkdownSanitizer.escape(singleLineName(player))))
                .toList();
        return splitLeaderboard(heading, lines);
    }

    private String singleLineName(LeaderboardEntryDto player) {
        return player.displayName().replaceAll("\\R", " ");
    }

    private String leaderboardLine(LeaderboardEntryDto player, String displayName) {
        return "%d. %s - %d (%d %s)".formatted(
                player.rank(),
                displayName,
                player.rating(),
                player.gamesPlayed(),
                getGamesWord(player.gamesPlayed())
        );
    }

    private List<String> splitLeaderboard(String heading, List<String> lines) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder(heading).append("\n\n");
        int linesInCurrentChunk = 0;
        for (String line : lines) {
            if (linesInCurrentChunk > 0
                    && current.length() + line.length() + 1 > DISCORD_MESSAGE_CHUNK_SIZE) {
                chunks.add(current.toString().stripTrailing());
                current = new StringBuilder(heading).append(" — продолжение\n\n");
                linesInCurrentChunk = 0;
            }
            current.append(line).append('\n');
            linesInCurrentChunk++;
        }
        chunks.add(current.toString().stripTrailing());
        return chunks;
    }

    private String getGamesWord(int games) {
        int lastTwoDigits = games % 100;
        if (lastTwoDigits >= 11 && lastTwoDigits <= 14) {
            return "игр";
        }
        return switch (games % 10) {
            case 1 -> "игра";
            case 2, 3, 4 -> "игры";
            default -> "игр";
        };
    }
}
