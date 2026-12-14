package com.mkx.ranked.discord.formatter.ranked;

import com.mkx.ranked.model.dto.MatchReportPreviewDto;
import com.mkx.ranked.model.dto.MatchResult;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Component;
import java.awt.Color;

@Component
public class RankedMatchFormatter {

    private static final Color INFORMATION_COLOR = new Color(0, 255, 200);

    public MessageEmbed matchReportConfirmation(MatchReportPreviewDto preview) {
        return new EmbedBuilder()
                .setTitle("Подтверждение результата матча FT5")
                .setColor(INFORMATION_COLOR)
                .setDescription("""
                        **%s** заявляет о завершении матча.

                        **Заявленный счет:**
                        - **%s:** %d
                        - **%s:** %d

                        <@%d>, подтвердите или отклоните этот результат.
                        """.formatted(
                        preview.reporterDisplayName(),
                        preview.reporterDisplayName(),
                        preview.reporterScore(),
                        preview.opponentDisplayName(),
                        preview.opponentScore(),
                        preview.opponentDiscordId()
                ))
                .setFooter("Матч будет учтен только после подтверждения соперником.")
                .build();
    }

    public MessageEmbed matchRegistered(MatchResult result, long confirmedByDiscordId) {
        return new EmbedBuilder()
                .setTitle("Матч зарегистрирован")
                .setColor(Color.GREEN)
                .setDescription("""
                        Результат подтвержден <@%d>.

                        **Итоговый счет:** FT5 (%d : %d)

                        **Победитель:** <@%d> (`+%d MMR`, новый рейтинг: **%d**)
                        **Проигравший:** <@%d> (`%d MMR`, новый рейтинг: **%d**)
                        """.formatted(
                        confirmedByDiscordId,
                        result.winnerScore(),
                        result.loserScore(),
                        result.winnerDiscordId(),
                        result.deltaWinner(),
                        result.newWinnerRating(),
                        result.loserDiscordId(),
                        result.deltaLoser(),
                        result.newLoserRating()
                ))
                .setFooter("Match #" + result.matchId())
                .build();
    }

    public MessageEmbed matchRejected(long reporterDiscordId, long opponentDiscordId, long rejectedByDiscordId) {
        return new EmbedBuilder()
                .setTitle("Запись матча отменена")
                .setColor(Color.RED)
                .setDescription("""
                        Заявленный результат матча между <@%d> и <@%d> был отклонен <@%d>.

                        Рейтинг игроков не изменился.
                        """.formatted(reporterDiscordId, opponentDiscordId, rejectedByDiscordId))
                .build();
    }
}
