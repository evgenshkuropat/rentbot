package com.yourapp.rentbot.ui;

import com.yourapp.rentbot.domain.UserFilter;
import com.yourapp.rentbot.i18n.Language;
import java.util.Set;

/** Admin-only pilot. Deep links reuse the existing text handlers without new update types. */
public final class WidgetMenu {
    private WidgetMenu() {}
    private static final Set<String> ACTIONS = Set.of("open", "search", "filter", "favorites", "premium", "legacy");

    public static String action(String text, long chatId, long userId, long adminId) {
        if (chatId != userId || userId != adminId) return null;
        if (text.equalsIgnoreCase("/widget")) return "open";
        if (!text.startsWith("/start widget_")) return null;
        String action = text.substring("/start widget_".length());
        return ACTIONS.contains(action) ? action : null;
    }

    public static String failure(Exception error, String token) {
        if (!(error instanceof org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException api)) {
            return "errorType=" + error.getClass().getSimpleName();
        }
        String description = api.getApiResponse();
        if (description == null || description.isBlank()) description = "no_api_description";
        if (token != null && !token.isBlank()) description = description.replace(token, "[redacted]");
        description = description.replaceAll("https?://[^\\s]+", "[url]")
                .replaceAll("[0-9]{5,}:[A-Za-z0-9_-]+", "[redacted]")
                .replaceAll("[\\p{Z}\\s\\p{Cc}]+", " ").trim();
        return "code=" + api.getErrorCode() + " description=" + description.substring(0, Math.min(240, description.length()))
                + (api.getCause() == null ? "" : " cause=" + api.getCause().getClass().getSimpleName());
    }

    public static String label(Language lang, String key) {
        String[] values = switch (key) {
            case "open" -> new String[]{"✨ Нове меню", "✨ Новое меню", "✨ Nové menu", "✨ New menu"};
            case "search" -> new String[]{"🔍 Знайти житло", "🔍 Найти жильё", "🔍 Najít bydlení", "🔍 Find a home"};
            case "filter" -> new String[]{"⚙️ Мій пошук", "⚙️ Мой поиск", "⚙️ Moje hledání", "⚙️ My search"};
            case "favorites" -> new String[]{"⭐ Обране", "⭐ Избранное", "⭐ Oblíbené", "⭐ Favorites"};
            case "premium" -> new String[]{"💎 Premium", "💎 Premium", "💎 Premium", "💎 Premium"};
            case "legacy" -> new String[]{"Звичайне меню", "Обычное меню", "Původní menu", "Classic menu"};
            case "active" -> new String[]{"● Пошук активний", "● Поиск активен", "● Hledání je aktivní", "● Search is active"};
            case "paused" -> new String[]{"Пошук зупинено", "Поиск остановлен", "Hledání je pozastavené", "Search is paused"};
            case "caption" -> new String[]{"Тестове меню. Не відображається? Натисніть /menu.", "Тестовое меню. Не отображается? Нажмите /menu.", "Testovací menu. Nezobrazuje se? Použijte /menu.", "Test menu. Cannot see it? Use /menu."};
            case "fallback" -> new String[]{"Віджет поки недоступний. Звичайне меню працює.", "Виджет пока недоступен. Обычное меню работает.", "Widget zatím není dostupný. Původní menu funguje.", "The widget is not available yet. The classic menu still works."};
            default -> throw new IllegalArgumentException("Unknown widget label");
        };
        return values[switch (lang) { case RU -> 1; case CZ -> 2; case EN -> 3; default -> 0; }];
    }

    public static String render(UserFilter user, Language lang, String username) {
        String name = username == null ? "" : username.replaceFirst("^@", "");
        if (!name.matches("[A-Za-z0-9_]{5,32}")) throw new IllegalArgumentException("Invalid bot username");
        String city = user.getRegion() == null ? "—" : user.getRegion().getTitle();
        String layout = user.getLayout() == null ? "—" : user.getLayout();
        String price = user.getMaxPrice() == null ? "—" : user.getMaxPrice() + " Kč";
        StringBuilder html = new StringBuilder("""
                <style>
                body{font-family:system-ui;margin:12px;color:var(--tg-theme-text-color)}
                .head{font-size:23px;font-weight:700;margin-bottom:8px}
                .card{padding:14px;border-radius:16px;background:var(--tg-theme-secondary-bg-color);margin-bottom:12px}
                .status{color:var(--tg-theme-accent-text-color);font-size:13px;margin-bottom:8px}
                .summary{line-height:1.6;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
                .grid{display:grid;grid-template-columns:1fr 1fr;gap:8px}
                a{display:block;text-decoration:none;text-align:center;padding:13px 6px;border-radius:12px;background:var(--tg-theme-secondary-bg-color);color:var(--tg-theme-text-color);font-size:14px}
                .primary{grid-column:1 / -1;background:var(--tg-theme-button-color);color:var(--tg-theme-button-text-color);font-weight:600}
                .legacy{margin-top:10px;font-size:13px;color:var(--tg-theme-link-color)}
                </style><div class="head">🏡 Zhytlo CZ</div><div class="card"><div class="status">
                """);
        html.append(escape(label(lang, user.isActive() ? "active" : "paused")))
                .append("</div><div class=\"summary\">📍 ").append(escape(city))
                .append("<br>🛏 ").append(escape(layout)).append(" · ").append(escape(price))
                .append("</div></div><div class=\"grid\">");
        for (String action : new String[]{"search", "filter", "favorites", "premium"}) {
            html.append(link(name, action, label(lang, action), action.equals("search") ? "primary" : ""));
        }
        return html.append("</div>").append(link(name, "legacy", label(lang, "legacy"), "legacy")).toString();
    }

    private static String link(String name, String action, String label, String css) {
        return "<a class=\"" + css + "\" href=\"https://t.me/" + name + "?start=widget_" + action + "\">" + escape(label) + "</a>";
    }

    private static String escape(String text) {
        return text == null ? "—" : text.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
