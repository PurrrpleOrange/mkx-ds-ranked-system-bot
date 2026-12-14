package com.mkx.ranked.service.leaderboard;

import com.mkx.ranked.repository.LeaderboardPublicationRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LeaderboardUpdateRequests {

    private final LeaderboardPublicationRepository publications;
    private final ApplicationEventPublisher events;

    public LeaderboardUpdateRequests(LeaderboardPublicationRepository publications, ApplicationEventPublisher events) {
        this.publications = publications;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void request(long seasonId) {
        request(seasonId, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void request(long seasonId, Long announcementChannelId) {
        publications.requestUpdate(seasonId, announcementChannelId);
        events.publishEvent(new Requested());
    }

    public record Requested() {
    }
}
