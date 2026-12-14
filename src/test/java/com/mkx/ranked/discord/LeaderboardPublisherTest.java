package com.mkx.ranked.discord;

import com.mkx.ranked.discord.formatter.AdminMessageFormatter;
import com.mkx.ranked.model.dto.LeaderboardEntryDto;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.repository.LeaderboardPublicationRepository;
import com.mkx.ranked.repository.LeaderboardPublicationRepository.PendingPublication;
import com.mkx.ranked.repository.LeaderboardPublicationRepository.PublicationPart;
import com.mkx.ranked.service.LeaderboardService;
import com.mkx.ranked.service.LeaderboardService.SeasonLeaderboard;
import com.mkx.ranked.service.SeasonService;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.SelfUser;
import net.dv8tion.jda.api.entities.channel.concrete.NewsChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.MessageEditAction;
import net.dv8tion.jda.api.requests.restaction.pagination.MessagePaginationAction;
import net.dv8tion.jda.api.requests.restaction.pagination.PaginationAction.PaginationIterator;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LeaderboardPublisherTest {

    private final JDA jda = mock(JDA.class);
    private final TextChannel channel = mock(TextChannel.class);
    private final LeaderboardPublicationRepository publications = mock(LeaderboardPublicationRepository.class);
    private final LeaderboardService leaderboardService = mock(LeaderboardService.class);
    private final SeasonService seasonService = mock(SeasonService.class);
    private final AdminMessageFormatter formatter = new AdminMessageFormatter();
    private final LeaderboardPublisher publisher = new LeaderboardPublisher(
            jda, "123", publications, leaderboardService, seasonService, formatter, mock(TaskScheduler.class)
    );

    @BeforeEach
    void setUp() {
        when(jda.getChannelById(GuildMessageChannel.class, 123L)).thenReturn(channel);
    }

    @Test
    void waitsForTheAnnouncementToSucceedBeforeSendingTheLeaderboard() {
        var pending = new PendingPublication(1L, null, 1, 789L, null);
        var retry = new PendingPublication(1L, null, 1, 789L, 400L);
        when(publications.findPending(true)).thenReturn(List.of(pending), List.of(retry));
        SeasonLeaderboard leaderboard = standings(SeasonStatus.ACTIVE, List.of());
        when(seasonService.getSeasonById(1L)).thenReturn(leaderboard.season());
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(leaderboard);

        GuildMessageChannel announcements = mock(GuildMessageChannel.class);
        when(jda.getChannelById(GuildMessageChannel.class, 789L)).thenReturn(announcements);
        when(announcements.getLatestMessageIdLong()).thenReturn(400L);
        MessageCreateAction sendAnnouncement = mock(MessageCreateAction.class);
        when(announcements.sendMessageEmbeds(any(MessageEmbed.class))).thenReturn(sendAnnouncement);
        when(sendAnnouncement.setNonce("mkx-start-1")).thenReturn(sendAnnouncement);
        ErrorResponseException unavailable = mock(ErrorResponseException.class);
        when(sendAnnouncement.complete()).thenThrow(unavailable).thenReturn(mock(Message.class));
        history(announcements);

        MessageCreateAction sendLeaderboard = mock(MessageCreateAction.class);
        Message sent = mock(Message.class);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(sendLeaderboard);
        when(sendLeaderboard.setNonce(anyString())).thenReturn(sendLeaderboard);
        when(sendLeaderboard.complete()).thenReturn(sent);
        when(sent.getIdLong()).thenReturn(456L);

        publisher.publishPending();

        verify(publications).beginAnnouncement(1L, 400L);
        verify(publications, never()).markAnnounced(1L);
        verifyNoInteractions(leaderboardService, channel);

        publisher.publishPending();

        var order = inOrder(sendAnnouncement, publications, channel);
        order.verify(sendAnnouncement, times(2)).complete();
        order.verify(publications).markAnnounced(1L);
        order.verify(channel).sendMessage(any(MessageCreateData.class));
        order.verify(publications).markPublished(retry);
    }

    @Test
    void recoversAnAlreadySentAnnouncementWhenLeaderboardIsDisabled() {
        var pending = new PendingPublication(1L, null, 1, 789L, 400L);
        when(publications.findPending(false)).thenReturn(List.of(pending));
        SeasonDto season = standings(SeasonStatus.ACTIVE, List.of()).season();
        when(seasonService.getSeasonById(1L)).thenReturn(season);
        GuildMessageChannel announcements = mock(GuildMessageChannel.class);
        when(jda.getChannelById(GuildMessageChannel.class, 789L)).thenReturn(announcements);
        var iterator = history(announcements);
        when(iterator.hasNext()).thenReturn(true, false);
        Message earlierAnnouncement = mock(Message.class);
        when(earlierAnnouncement.getIdLong()).thenReturn(450L);
        SelfUser bot = jda.getSelfUser();
        when(earlierAnnouncement.getAuthor()).thenReturn(bot);
        when(earlierAnnouncement.getEmbeds()).thenReturn(List.of(formatter.seasonActivatedAnnouncement(season)));
        when(iterator.next()).thenReturn(earlierAnnouncement);
        var disabledPublisher = new LeaderboardPublisher(
                jda, "", publications, leaderboardService, seasonService, formatter, mock(TaskScheduler.class)
        );

        disabledPublisher.publishPending();

        verify(publications).markAnnounced(1L);
        verify(announcements, never()).sendMessageEmbeds(any(MessageEmbed.class));
        verify(publications, never()).markPublished(pending);
        verifyNoInteractions(leaderboardService, channel);
    }

    private PaginationIterator<Message> history(GuildMessageChannel target) {
        SelfUser bot = mock(SelfUser.class);
        when(jda.getSelfUser()).thenReturn(bot);
        when(bot.getIdLong()).thenReturn(999L);
        MessagePaginationAction history = mock(MessagePaginationAction.class);
        @SuppressWarnings("unchecked")
        PaginationIterator<Message> iterator = mock(PaginationIterator.class);
        when(target.getIterableHistory()).thenReturn(history);
        when(history.iterator()).thenReturn(iterator);
        return iterator;
    }

    @Test
    void createsOneMessageForAnEmptySeason() {
        var pending = new PendingPublication(1L, null, 1, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(standings(SeasonStatus.ACTIVE, List.of()));
        MessageCreateAction send = mock(MessageCreateAction.class);
        Message sent = mock(Message.class);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(send);
        when(send.setNonce(anyString())).thenReturn(send);
        when(send.complete()).thenReturn(sent);
        when(sent.getIdLong()).thenReturn(456L);

        publisher.publishPending();

        var data = ArgumentCaptor.forClass(MessageCreateData.class);
        verify(channel).sendMessage(data.capture());
        assertTrue(data.getValue().getContent().contains("Текущий рейтинг сезона № 7"));
        assertTrue(data.getValue().getContent().contains("Таблица лидеров пуста"));
        assertTrue(data.getValue().getFiles().isEmpty());
        verify(publications).setChannel(1L, 123L);
        verify(publications).beginSend(eq(1L), eq(0), eq(0L), anyString());
        verify(publications).finishSend(1L, 0, 456L);
        verify(publications).markPublished(pending);
    }

    @Test
    void retriesAnUnavailableChannelThenCreatesAndEditsAnAnnouncementChannelLeaderboard() {
        var initial = new PendingPublication(1L, null, 1, null, null);
        var update = new PendingPublication(1L, 123L, 2, null, null);
        when(publications.findPending(true)).thenReturn(List.of(initial), List.of(initial), List.of(update));
        NewsChannel news = mock(NewsChannel.class);
        when(jda.getChannelById(GuildMessageChannel.class, 123L)).thenReturn(null, news, news);
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(
                standings(SeasonStatus.ACTIVE, List.of()),
                standings(SeasonStatus.ACTIVE, List.of(entry(1)))
        );
        MessageCreateAction send = mock(MessageCreateAction.class);
        Message sent = mock(Message.class);
        when(news.sendMessage(any(MessageCreateData.class))).thenReturn(send);
        when(send.setNonce(anyString())).thenReturn(send);
        when(send.complete()).thenReturn(sent);
        when(sent.getIdLong()).thenReturn(456L);
        when(news.editMessageById(eq(456L), any(MessageEditData.class)))
                .thenReturn(mock(MessageEditAction.class));

        publisher.publishPending();

        verify(publications, never()).setChannel(anyLong(), anyLong());
        verify(publications, never()).markPublished(initial);
        verifyNoInteractions(leaderboardService, news);

        publisher.publishPending();

        verify(news).sendMessage(any(MessageCreateData.class));
        verify(publications).setChannel(1L, 123L);
        verify(publications).finishSend(1L, 0, 456L);
        verify(publications).markPublished(initial);

        when(publications.findParts(1L)).thenReturn(List.of(new PublicationPart(0, 456L, 0, null)));
        publisher.publishPending();

        var edit = ArgumentCaptor.forClass(MessageEditData.class);
        verify(news).editMessageById(eq(456L), edit.capture());
        assertTrue(edit.getValue().getContent().contains("1. Player 1 - 1000 (1 игра)"));
        verify(news, times(1)).sendMessage(any(MessageCreateData.class));
        verify(publications).markPublished(update);
    }

    @Test
    void editsTheSameMessageForAMatchRollbackAndSeasonFinish() {
        var pending = new PendingPublication(1L, 123L, 2, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        when(publications.findParts(1L)).thenReturn(List.of(new PublicationPart(0, 456L, 0, null)));
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(
                standings(SeasonStatus.ACTIVE, List.of(entry(1))),
                standings(SeasonStatus.ACTIVE, List.of()),
                standings(SeasonStatus.FINISHED, List.of())
        );
        when(channel.editMessageById(eq(456L), any(MessageEditData.class))).thenReturn(mock(MessageEditAction.class));

        publisher.publishPending();
        publisher.publishPending();
        publisher.publishPending();

        var edits = ArgumentCaptor.forClass(MessageEditData.class);
        verify(channel, times(3)).editMessageById(eq(456L), edits.capture());
        assertTrue(edits.getAllValues().get(0).getContent().contains("1. Player 1 - 1000 (1 игра)"));
        assertTrue(edits.getAllValues().get(1).getContent().contains("Таблица лидеров пуста"));
        assertTrue(edits.getAllValues().get(2).getContent().contains("Итоговые результаты сезона № 7"));
        verify(channel, never()).sendMessage(any(MessageCreateData.class));
    }

    @Test
    void recoversAMessageWhenItsIdWasNotSaved() {
        var pending = new PendingPublication(1L, 123L, 2, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        when(publications.findParts(1L)).thenReturn(List.of(new PublicationPart(0, null, 400L, "nonce")));
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(standings(SeasonStatus.ACTIVE, List.of(entry(1))));
        SelfUser bot = mock(SelfUser.class);
        when(jda.getSelfUser()).thenReturn(bot);
        when(bot.getIdLong()).thenReturn(999L);
        Message sent = mock(Message.class);
        when(sent.getIdLong()).thenReturn(456L);
        when(sent.getAuthor()).thenReturn(bot);
        when(sent.getContentRaw()).thenReturn("Previous ranking\n\n-# MKX Ranked · ID сезона 1");
        MessagePaginationAction history = mock(MessagePaginationAction.class);
        @SuppressWarnings("unchecked")
        PaginationIterator<Message> iterator = mock(PaginationIterator.class);
        when(channel.getIterableHistory()).thenReturn(history);
        when(history.iterator()).thenReturn(iterator);
        when(iterator.hasNext()).thenReturn(true, false);
        when(iterator.next()).thenReturn(sent);
        when(channel.editMessageById(eq(456L), any(MessageEditData.class))).thenReturn(mock(MessageEditAction.class));

        publisher.publishPending();

        verify(channel).editMessageById(eq(456L), any(MessageEditData.class));
        verify(publications).finishSend(1L, 0, 456L);
        verify(publications).markPublished(pending);
        verify(channel, never()).sendMessage(any(MessageCreateData.class));
    }

    @Test
    void publishesEveryRankAsTextAndEditsEveryPartWhenTheSeasonFinishes() {
        var pending = new PendingPublication(1L, 123L, 3, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        List<LeaderboardEntryDto> players = IntStream.rangeClosed(1, 200).mapToObj(this::entry).toList();
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(
                standings(SeasonStatus.ACTIVE, players), standings(SeasonStatus.FINISHED, players));
        MessageCreateAction send = mock(MessageCreateAction.class);
        Message sent = mock(Message.class);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(send);
        when(send.setNonce(anyString())).thenReturn(send);
        when(send.complete()).thenReturn(sent);
        var nextId = new AtomicLong(456L);
        when(sent.getIdLong()).thenAnswer(invocation -> nextId.getAndIncrement());

        publisher.publishPending();

        int partCount = Math.toIntExact(nextId.get() - 456L);
        assertTrue(partCount > 1);
        var messages = ArgumentCaptor.forClass(MessageCreateData.class);
        verify(channel, times(partCount)).sendMessage(messages.capture());
        for (MessageCreateData data : messages.getAllValues()) {
            assertTrue(data.getContent().length() <= Message.MAX_CONTENT_LENGTH);
            assertTrue(data.getFiles().isEmpty());
        }
        List<String> rankLines = messages.getAllValues().stream()
                .flatMap(data -> data.getContent().lines())
                .filter(line -> !line.isBlank() && Character.isDigit(line.charAt(0)))
                .toList();
        assertEquals(players.stream()
                .map(player -> "%d. %s - 1000 (1 игра)".formatted(player.rank(), player.displayName()))
                .toList(), rankLines);
        List<PublicationPart> savedParts = IntStream.range(0, partCount)
                .mapToObj(index -> new PublicationPart(index, 456L + index, 0, null))
                .toList();
        savedParts.forEach(part -> verify(publications).finishSend(1L, part.index(), part.messageId()));

        when(publications.findParts(1L)).thenReturn(savedParts);
        when(channel.editMessageById(anyLong(), any(MessageEditData.class)))
                .thenReturn(mock(MessageEditAction.class));

        publisher.publishPending();

        for (PublicationPart part : savedParts) {
            var edit = ArgumentCaptor.forClass(MessageEditData.class);
            verify(channel).editMessageById(eq(part.messageId().longValue()), edit.capture());
            assertTrue(edit.getValue().getContent().contains("Итоговые результаты сезона № 7"));
            assertTrue(edit.getValue().getAttachments().isEmpty());
        }
        verify(channel, times(partCount)).sendMessage(any(MessageCreateData.class));
    }

    @Test
    void removesUnneededContinuationsWhenTableShrinks() {
        var pending = new PendingPublication(1L, 123L, 3, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        when(publications.findParts(1L)).thenReturn(List.of(
                new PublicationPart(0, 456L, 0, null),
                new PublicationPart(1, 457L, 0, null),
                new PublicationPart(2, 458L, 0, null)
        ));
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(standings(SeasonStatus.ACTIVE, List.of(entry(1))));
        when(channel.editMessageById(eq(456L), any(MessageEditData.class))).thenReturn(mock(MessageEditAction.class));
        @SuppressWarnings("unchecked")
        AuditableRestAction<Void> delete = mock(AuditableRestAction.class);
        when(channel.deleteMessageById(457L)).thenReturn(delete);
        when(channel.deleteMessageById(458L)).thenReturn(delete);

        publisher.publishPending();

        verify(channel).editMessageById(eq(456L), any(MessageEditData.class));
        verify(channel).deleteMessageById(457L);
        verify(channel).deleteMessageById(458L);
        verify(publications).removePart(1L, 1);
        verify(publications).removePart(1L, 2);
        verify(publications).markPublished(pending);
        verify(channel, never()).sendMessage(any(MessageCreateData.class));
    }

    @Test
    void recreatesDeletedPartBeforeItsContinuations() {
        var pending = new PendingPublication(1L, 123L, 3, null, null);
        when(publications.findPending(true)).thenReturn(List.of(pending));
        when(publications.findParts(1L)).thenReturn(List.of(
                new PublicationPart(0, 456L, 0, null),
                new PublicationPart(1, 457L, 0, null),
                new PublicationPart(2, 458L, 0, null)
        ));
        List<LeaderboardEntryDto> players = IntStream.rangeClosed(1, 200).mapToObj(this::entry).toList();
        when(leaderboardService.getSeasonLeaderboard(1L)).thenReturn(standings(SeasonStatus.ACTIVE, players));
        when(channel.editMessageById(eq(456L), any(MessageEditData.class))).thenReturn(mock(MessageEditAction.class));
        MessageEditAction missing = mock(MessageEditAction.class);
        ErrorResponseException unknownMessage = mock(ErrorResponseException.class);
        when(unknownMessage.getErrorResponse()).thenReturn(ErrorResponse.UNKNOWN_MESSAGE);
        when(missing.complete()).thenThrow(unknownMessage);
        when(channel.editMessageById(eq(457L), any(MessageEditData.class))).thenReturn(missing);
        @SuppressWarnings("unchecked")
        AuditableRestAction<Void> delete = mock(AuditableRestAction.class);
        when(channel.deleteMessageById(458L)).thenReturn(delete);
        MessageCreateAction send = mock(MessageCreateAction.class);
        Message sent = mock(Message.class);
        when(channel.sendMessage(any(MessageCreateData.class))).thenReturn(send);
        when(send.setNonce(anyString())).thenReturn(send);
        when(send.complete()).thenReturn(sent);
        var nextId = new AtomicLong(500L);
        when(sent.getIdLong()).thenAnswer(invocation -> nextId.getAndIncrement());

        publisher.publishPending();

        var order = inOrder(channel);
        order.verify(channel).editMessageById(eq(456L), any(MessageEditData.class));
        order.verify(channel).editMessageById(eq(457L), any(MessageEditData.class));
        order.verify(channel).deleteMessageById(458L);
        order.verify(channel, atLeastOnce()).sendMessage(any(MessageCreateData.class));
        verify(publications).finishSend(1L, 1, 500L);
        verify(publications).finishSend(1L, 2, 501L);
        verify(publications).markPublished(pending);
    }

    private SeasonLeaderboard standings(SeasonStatus status, List<LeaderboardEntryDto> entries) {
        return new SeasonLeaderboard(new SeasonDto(1L, 7, "Season", status, null, null, null), entries);
    }

    private LeaderboardEntryDto entry(int rank) {
        return new LeaderboardEntryDto(rank, rank, (long) rank, "player", "Player " + rank, 1000, 1, "Tier", "");
    }
}
