package com.mkx.ranked.discord;

import com.mkx.ranked.discord.formatter.admin.AdminMessageFormatter;
import com.mkx.ranked.discord.formatter.admin.AdminSeasonFormatter;
import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.enums.SeasonStatus;
import com.mkx.ranked.repository.LeaderboardPublicationRepository;
import com.mkx.ranked.repository.LeaderboardPublicationRepository.PendingPublication;
import com.mkx.ranked.repository.LeaderboardPublicationRepository.PublicationPart;
import com.mkx.ranked.service.leaderboard.LeaderboardService;
import com.mkx.ranked.service.leaderboard.LeaderboardService.SeasonLeaderboard;
import com.mkx.ranked.service.leaderboard.LeaderboardUpdateRequests;
import com.mkx.ranked.service.season.SeasonQueryService;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.function.Predicate;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

@Component
public class LeaderboardPublisher {

    private static final Logger log = LoggerFactory.getLogger(LeaderboardPublisher.class);

    private final JDA jda;
    private final long channelId;
    private final LeaderboardPublicationRepository publications;
    private final LeaderboardService leaderboardService;
    private final SeasonQueryService seasonQueries;
    private final AdminMessageFormatter formatter;
    private final AdminSeasonFormatter seasonFormatter;
    private final TaskScheduler scheduler;

    public LeaderboardPublisher(
            JDA jda,
            @Value("${discord.leaderboard-channel-id}") String channelId,
            LeaderboardPublicationRepository publications,
            LeaderboardService leaderboardService,
            SeasonQueryService seasonQueries,
            AdminMessageFormatter formatter,
            AdminSeasonFormatter seasonFormatter,
            TaskScheduler scheduler
    ) {
        this.jda = jda;
        this.channelId = channelId.isBlank() ? 0 : Long.parseLong(channelId.strip());
        this.publications = publications;
        this.leaderboardService = leaderboardService;
        this.seasonQueries = seasonQueries;
        this.formatter = formatter;
        this.seasonFormatter = seasonFormatter;
        this.scheduler = scheduler;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        schedulePublication();
    }

    @TransactionalEventListener(classes = LeaderboardUpdateRequests.Requested.class)
    public void onLeaderboardChanged() {
        schedulePublication();
    }

    private void schedulePublication() {
        scheduler.schedule(this::publishPending, Instant.now());
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 30_000)
    synchronized void publishPending() {
        boolean leaderboardEnabled = channelId != 0;
        for (PendingPublication publication : publications.findPending(leaderboardEnabled)) {
            try {
                if (publication.announcementChannelId() != null) {
                    publishStartAnnouncement(publication);
                }
                if (leaderboardEnabled) {
                    publish(publication);
                    publications.markPublished(publication);
                }
            } catch (RuntimeException exception) {
                log.warn("Failed to publish season announcement or leaderboard for season ID {}; will retry",
                        publication.seasonId(), exception);
            }
        }
    }

    private void publishStartAnnouncement(PendingPublication publication) {
        long seasonId = publication.seasonId();
        long announcementChannelId = publication.announcementChannelId();
        GuildMessageChannel channel = jda.getChannelById(GuildMessageChannel.class, announcementChannelId);
        if (channel == null) {
            throw new IllegalStateException("Discord season announcement channel is unavailable: " + announcementChannelId);
        }

        SeasonDto season = seasonQueries.getSeasonById(seasonId);
        MessageEmbed announcement = seasonFormatter.seasonActivatedAnnouncement(season);
        Long searchAfter = publication.announcementSearchAfterMessageId();
        if (searchAfter == null) {
            publications.beginAnnouncement(seasonId, channel.getLatestMessageIdLong());
        } else {
            String footer = announcement.getFooter().getText();
            Long sentId = findSentMessage(channel, searchAfter, message -> message.getEmbeds().stream()
                    .anyMatch(embed -> embed.getFooter() != null && footer.equals(embed.getFooter().getText())));
            if (sentId != null) {
                publications.markAnnounced(seasonId);
                return;
            }
        }

        // Reuse the nonce if Discord accepted the notice but the response or database update failed.
        channel.sendMessageEmbeds(announcement)
                .setNonce("mkx-start-" + Long.toString(seasonId, 36))
                .complete();
        publications.markAnnounced(seasonId);
    }

    private void publish(PendingPublication publication) {
        long seasonId = publication.seasonId();
        long targetChannelId = publication.channelId() == null ? channelId : publication.channelId();
        TextChannel channel = jda.getTextChannelById(targetChannelId);
        if (channel == null) {
            throw new IllegalStateException("Discord leaderboard channel is unavailable: " + targetChannelId);
        }

        SeasonLeaderboard leaderboard = leaderboardService.getSeasonLeaderboard(seasonId);
        boolean finished = leaderboard.season().status() == SeasonStatus.FINISHED;
        List<String> messages = formatter.leaderboardPublication(
                leaderboard.season().seasonNumber(), finished, leaderboard.entries());

        if (publication.channelId() == null) {
            publications.setChannel(seasonId, targetChannelId);
        }

        NavigableMap<Integer, PublicationPart> existing = new TreeMap<>();
        publications.findParts(seasonId).forEach(part -> existing.put(part.index(), part));
        for (int index = 0; index < messages.size(); index++) {
            String message = messages.get(index) + marker(seasonId, index);
            PublicationPart part = existing.get(index);
            if (part != null) {
                Long messageId = resolveMessageId(channel, seasonId, part);
                if (messageId != null) {
                    if (editIfPresent(channel, messageId, message)) {
                        if (part.messageId() == null) {
                            publications.finishSend(seasonId, index, messageId);
                        }
                        continue;
                    }
                    // Restore channel order by recreating continuations after the missing part.
                    removeParts(channel, seasonId, existing.tailMap(index, false));
                    publications.removePart(seasonId, index);
                    existing.remove(index);
                    part = null;
                }
            }
            sendPart(channel, seasonId, index, message, part);
        }
        removeParts(channel, seasonId, existing.tailMap(messages.size(), true));
    }

    private void sendPart(TextChannel channel, long seasonId, int index, String message, PublicationPart attempt) {
        String nonce;
        if (attempt == null) {
            // Persist each attempt before sending so a retry can recover a message accepted by Discord.
            nonce = UUID.randomUUID().toString().substring(0, 25);
            publications.beginSend(seasonId, index, channel.getLatestMessageIdLong(), nonce);
        } else {
            nonce = attempt.sendNonce();
        }

        var data = new MessageCreateBuilder().setContent(message).setAllowedMentions(List.of()).build();
        long messageId = channel.sendMessage(data).setNonce(nonce).complete().getIdLong();
        if (attempt != null) {
            // A successful retry can return a message created by the original request.
            editMessage(channel, messageId, message);
        }
        publications.finishSend(seasonId, index, messageId);
    }

    private void removeParts(TextChannel channel, long seasonId, NavigableMap<Integer, PublicationPart> parts) {
        var iterator = parts.descendingMap().values().iterator();
        while (iterator.hasNext()) {
            PublicationPart part = iterator.next();
            Long messageId = resolveMessageId(channel, seasonId, part);
            if (messageId != null) {
                try {
                    channel.deleteMessageById(messageId).complete();
                } catch (ErrorResponseException exception) {
                    if (exception.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                        throw exception;
                    }
                }
            }
            publications.removePart(seasonId, part.index());
            iterator.remove();
        }
    }

    private Long resolveMessageId(TextChannel channel, long seasonId, PublicationPart part) {
        if (part.messageId() != null) {
            return part.messageId();
        }

        String marker = marker(seasonId, part.index());
        return findSentMessage(channel, part.searchAfterMessageId(), message -> message.getContentRaw().endsWith(marker));
    }

    private Long findSentMessage(GuildMessageChannel channel, long searchAfter, Predicate<Message> matches) {
        long botId = jda.getSelfUser().getIdLong();
        for (Message message : channel.getIterableHistory()) {
            if (message.getIdLong() <= searchAfter) {
                break;
            }
            if (message.getAuthor().getIdLong() == botId && matches.test(message)) {
                return message.getIdLong();
            }
        }
        return null;
    }

    private String marker(long seasonId, int index) {
        String season = "\n\n-# MKX Ranked · ID сезона " + seasonId;
        return index == 0 ? season : season + " · Часть " + (index + 1);
    }

    private boolean editIfPresent(TextChannel channel, long messageId, String message) {
        try {
            editMessage(channel, messageId, message);
            return true;
        } catch (ErrorResponseException exception) {
            if (exception.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                throw exception;
            }
            return false;
        }
    }

    private void editMessage(TextChannel channel, long messageId, String message) {
        var data = new MessageEditBuilder()
                .setContent(message)
                .setAllowedMentions(List.of())
                .setAttachments(List.of())
                .build();
        channel.editMessageById(messageId, data).complete();
    }
}
