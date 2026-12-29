package com.yourapp.rentbot.bot;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

record AdminCommand(Type type, long argument) {
    enum Type {
        ADMIN, HEALTH, PREMIUM_STATUS, SENT, PREMIUM_PAYMENTS, OWNER_LIST, OWNER_VIEW,
        OWNER_ARCHIVE, REACTIVATE_INACTIVE, SEARCH_STATUS, REACTIVATE, MILESTONE1500;

        String command() {
            return this == ADMIN ? "/admin" : "/admin_" + name().toLowerCase(Locale.ROOT);
        }
    }

    static boolean isAdminText(String text) {
        return text.equalsIgnoreCase("/admin") || text.regionMatches(true, 0, "/admin_", 0, 7);
    }

    static Optional<AdminCommand> parse(String text) {
        String[] parts = text.strip().split("\\s+", 2);
        Optional<Type> match = Arrays.stream(Type.values())
                .filter(type -> type.command().equalsIgnoreCase(parts[0])).findFirst();
        if (match.isEmpty()) return Optional.empty();
        Type type = match.get();
        try {
            if (parts.length == 2 && !parts[1].matches("[0-9]+")) return Optional.empty();
            long value = parts.length == 2 ? Long.parseLong(parts[1]) : 0;
            if (parts.length == 2 && value == 0) return Optional.empty();
            return switch (type) {
                case ADMIN, HEALTH, PREMIUM_PAYMENTS -> value == 0
                        ? Optional.of(new AdminCommand(type, 0)) : Optional.empty();
                case PREMIUM_STATUS, SENT, OWNER_VIEW, OWNER_ARCHIVE -> value > 0
                        ? Optional.of(new AdminCommand(type, value)) : Optional.empty();
                case OWNER_LIST -> limited(type, value, 10, 50);
                case SEARCH_STATUS -> limited(type, value, 20, 100);
                case REACTIVATE, REACTIVATE_INACTIVE, MILESTONE1500 -> limited(type, value, 50, 100);
            };
        } catch (NumberFormatException overflow) {
            return Optional.empty();
        }
    }

    private static Optional<AdminCommand> limited(Type type, long value, int fallback, int maximum) {
        return Optional.of(new AdminCommand(type, value == 0 ? fallback : Math.min(value, maximum)));
    }

    int limit() {
        return Math.toIntExact(argument);
    }
}
