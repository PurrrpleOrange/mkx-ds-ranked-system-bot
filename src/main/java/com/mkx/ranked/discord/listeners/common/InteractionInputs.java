package com.mkx.ranked.discord.listeners.common;

import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

public final class InteractionInputs {

    private InteractionInputs() {
    }

    public static TextInput numericInput(String id, String placeholder, int maxLength) {
        return TextInput.create(id, TextInputStyle.SHORT)
                .setPlaceholder(placeholder)
                .setRequired(true)
                .setRequiredRange(1, maxLength)
                .build();
    }

    public static String requireModalValue(ModalInteractionEvent event, String id) {
        ModalMapping mapping = event.getValue(id);
        if (mapping == null || mapping.getAsString().isBlank()) {
            throw new IllegalArgumentException("Отсутствует обязательное поле `" + id + "`.");
        }
        return mapping.getAsString().trim();
    }

    public static String optionalModalValue(ModalInteractionEvent event, String id) {
        ModalMapping mapping = event.getValue(id);
        if (mapping == null || mapping.getAsString().isBlank()) {
            return null;
        }
        return mapping.getAsString().trim();
    }

    public static LocalDateTime parseDateTime(String value) {
        try {
            return LocalDateTime.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "Некорректная дата. Используйте ISO-формат, например `2026-12-01T20:00`."
            );
        }
    }

    public static long parsePositiveLong(String value, String fieldName) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed <= 0) {
                throw new NumberFormatException("not positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " должен быть положительным целым числом.");
        }
    }

    public static int parsePositiveInt(String value, String fieldName) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed <= 0) {
                throw new NumberFormatException("not positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " должен быть положительным 32-битным числом.");
        }
    }
}
