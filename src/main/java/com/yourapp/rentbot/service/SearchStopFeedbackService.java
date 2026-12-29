package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.SearchStopFeedback;
import com.yourapp.rentbot.repo.SearchStopFeedbackRepo;
import com.yourapp.rentbot.i18n.Language;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.*;
import java.time.Instant;
import java.util.*;

@Service
public class SearchStopFeedbackService {
    public enum Reason { FOUND_HOME, PAUSE, IRRELEVANT, TOO_MANY }
    private final SearchStopFeedbackRepo repo;
    public SearchStopFeedbackService(SearchStopFeedbackRepo repo) { this.repo = repo; }
    public Long create(Long userId) { return repo.saveAndFlush(new SearchStopFeedback(userId)).getId(); }
    @Transactional
    public boolean answer(Long userId, String callback) {
        String[] parts = callback.split(":");
        if (parts.length != 3 || !parts[0].equals("STOP_REASON")) return false;
        try {
            long id = Long.parseLong(parts[1]);
            Reason reason = Reason.valueOf(parts[2]);
            return repo.answer(id, userId, reason.name(), Instant.now()) == 1;
        } catch (IllegalArgumentException e) { return false; }
    }
    public String question(Language lang) { return switch (lang) {
        case RU -> "Почему остановили поиск? Ответ необязателен — он поможет улучшить бота.";
        case CZ -> "Proč jste zastavili hledání? Odpověď je dobrovolná a pomůže zlepšit bota.";
        case EN -> "Why did you stop searching? Answering is optional and helps improve the bot.";
        default -> "Чому зупинили пошук? Відповідь необов’язкова — вона допоможе покращити бота.";
    }; }
    public String thanks(Language lang) { return switch (lang) {
        case RU -> "Спасибо за ответ!"; case CZ -> "Děkujeme za odpověď!";
        case EN -> "Thank you for your feedback!"; default -> "Дякуємо за відповідь!";
    }; }
    public InlineKeyboardMarkup keyboard(Long id, Language lang) {
        String[] labels = switch (lang) {
            case RU -> new String[]{"Нашли жильё", "Временная пауза", "Не подходят объявления", "Слишком много уведомлений"};
            case CZ -> new String[]{"Našli jsme bydlení", "Dočasná pauza", "Nevhodné nabídky", "Příliš mnoho upozornění"};
            case EN -> new String[]{"Found a home", "Taking a break", "Listings do not match", "Too many notifications"};
            default -> new String[]{"Знайшли житло", "Тимчасова пауза", "Не підходять оголошення", "Забагато сповіщень"};
        };
        List<InlineKeyboardRow> rows = new ArrayList<>();
        for (Reason reason : Reason.values()) rows.add(new InlineKeyboardRow(InlineKeyboardButton.builder()
                .text(labels[reason.ordinal()]).callbackData("STOP_REASON:" + id + ":" + reason.name()).build()));
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }
    public String adminStats() {
        Instant cutoff = Instant.now().minusSeconds(30L * 24 * 3600);
        return "Причини зупинки за 30 днів (відповіді добровільні):\n"
                + "Зареєстровано зупинок: " + repo.countByCreatedAtAfter(cutoff)
                + "\nБез відповіді: " + repo.countByReasonIsNullAndCreatedAtAfter(cutoff)
                + "\nЗнайшли житло: " + repo.countByReasonAndCreatedAtAfter("FOUND_HOME", cutoff)
                + "\nПауза: " + repo.countByReasonAndCreatedAtAfter("PAUSE", cutoff)
                + "\nНе підходять оголошення: " + repo.countByReasonAndCreatedAtAfter("IRRELEVANT", cutoff)
                + "\nЗабагато сповіщень: " + repo.countByReasonAndCreatedAtAfter("TOO_MANY", cutoff);
    }
}
