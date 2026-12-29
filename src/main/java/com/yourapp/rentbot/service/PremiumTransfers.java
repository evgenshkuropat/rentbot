package com.yourapp.rentbot.service;

import com.yourapp.rentbot.i18n.Language;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@org.springframework.context.annotation.PropertySource(value = "file:./rentbot-accounts.local.properties", ignoreResourceNotFound = true)
public class PremiumTransfers {
    private final Map<String, String> destinations = new LinkedHashMap<>();

    public PremiumTransfers(@Value("${premium.bank.enabled:${PREMIUM_BANK_ENABLED:true}}") boolean enabled,
                            @Value("${PREMIUM_RB_ACCOUNT:${bank.5500:" + PaymentDestinations.RAIFFEISEN + "}}") String rb,
                            @Value("${PREMIUM_CESKA_ACCOUNT:${bank.0800:}}") String cs,
                            @Value("${PREMIUM_PRIVATBANK_URL:${PRIVATBANK:" + PaymentDestinations.PRIVATBANK + "}}") String privat,
                            @Value("${PREMIUM_PAYPAL_URL:${PAYPAL:" + PaymentDestinations.PAYPAL + "}}") String paypal,
                            @Value("${PREMIUM_REVOLUT_URL:${REVOLUT:" + PaymentDestinations.REVOLUT + "}}") String revolut) {
        if (!enabled) return;
        if (rb.strip().matches("(?:[0-9]{1,6}-)?[0-9]{1,10}/5500")) destinations.put("RAIFFEISEN", rb.strip());
        if (cs.strip().matches("(?:[0-9]{1,6}-)?[0-9]{1,10}/0800")) destinations.put("CESKA_SPORITELNA", cs.strip());
        addUrl("PRIVATBANK", privat.strip());
        addUrl("PAYPAL", paypal.strip());
        addUrl("REVOLUT", revolut.strip());
    }

    private void addUrl(String key, String url) {
        try {
            var uri = java.net.URI.create(url);
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null)
                destinations.put(key, url);
        } catch (IllegalArgumentException ignored) {
            // Do not display malformed payment links.
        }
    }

    public List<String> methods() { return List.copyOf(destinations.keySet()); }

    public String instructions(Language lang, String method, long id) {
        String note = switch (lang) {
            case RU -> "Укажите номер заявки как VS или в комментарии. После перевода нажмите «Я оплатил». Premium активируется на 30 дней после проверки.";
            case UA -> "Вкажіть номер заявки як VS або в коментарі. Після переказу натисніть «Я сплатив». Premium активується на 30 днів після перевірки.";
            case CZ -> "Číslo žádosti uveďte jako VS nebo do poznámky. Po převodu klepněte na „Zaplaceno“. Po ověření získáte Premium na 30 dní.";
            case EN -> "Use the reference as the variable symbol or payment note. After transferring, tap “I paid”. Premium starts for 30 days after verification.";
        };
        return " · 99 Kč\n\n" + destinations.get(method) + "\nVS: " + id + "\n\n" + note + "\n/paysupport";
    }

    public static String pending(Language lang) {
        return switch (lang) {
            case RU -> "Заявка на проверке. Не платите повторно.";
            case UA -> "Заявка на перевірці. Не сплачуйте повторно.";
            case CZ -> "Platbu ověřujeme. Neplaťte znovu.";
            case EN -> "Payment under review. Do not pay again.";
        } + " /paysupport";
    }
}
