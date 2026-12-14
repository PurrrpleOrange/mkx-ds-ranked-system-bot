package com.mkx.ranked.discord.listeners.common;

import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import java.util.List;

public final class InteractionReplies {

    private InteractionReplies() {
    }

    public static void replyMessageChunks(IReplyCallback event, List<String> chunks, boolean ephemeral) {
        event.reply(chunks.get(0)).setEphemeral(ephemeral).queue(hook -> {
            hook.setEphemeral(ephemeral);
            for (int i = 1; i < chunks.size(); i++) {
                hook.sendMessage(chunks.get(i)).queue();
            }
        });
    }

    public static void replyEmbedList(IReplyCallback event, List<MessageEmbed> embeds, boolean ephemeral) {
        int firstBatchEnd = Math.min(10, embeds.size());
        event.replyEmbeds(embeds.subList(0, firstBatchEnd)).setEphemeral(ephemeral).queue(hook -> {
            hook.setEphemeral(ephemeral);
            for (int from = firstBatchEnd; from < embeds.size(); from += 10) {
                int to = Math.min(from + 10, embeds.size());
                hook.sendMessageEmbeds(embeds.subList(from, to)).queue();
            }
        });
    }
}
