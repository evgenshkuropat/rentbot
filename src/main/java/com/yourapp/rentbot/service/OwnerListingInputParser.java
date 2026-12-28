package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.repo.RegionRepo;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.Optional;

@Service
public class OwnerListingInputParser {
    private final RegionRepo regionRepo;

    public OwnerListingInputParser(RegionRepo regionRepo) {
        this.regionRepo = regionRepo;
    }

    public Optional<Region> findRegion(String input) {
        String normalized = normalize(input);
        if (normalized.isBlank()) return Optional.empty();
        return regionRepo.findAll().stream()
                .filter(region -> normalize(region.getTitle()).equals(normalized)
                        || normalize(region.getCode()).equals(normalized))
                .findFirst()
                .or(() -> regionRepo.findAll().stream()
                        .filter(region -> normalize(region.getTitle()).contains(normalized)
                                || normalized.contains(normalize(region.getTitle())))
                        .findFirst());
    }

    public String layout(String text) {
        if (text == null) return null;
        String value = text.strip().toLowerCase(java.util.Locale.ROOT);
        if (value.matches("room|кімната|комната|kimnata|komnata|pokoj")) return "ROOM";
        if (value.matches("[1-8](?:\\s*\\+\\s*(?:kk|1)|\\s*kk)?|4\\+")) {
            return value.charAt(0) >= '4' ? "4" : value.substring(0, 1);
        }
        return null;
    }

    public Integer price(String text) {
        if (text == null) return null;
        String value = text.strip().replaceAll("(?iu)\\s*(?:Kč|CZK)$", "").strip();
        if (!value.matches("[0-9]+|[0-9]{1,3}(?:\\p{Zs}[0-9]{3})+")) return null;
        String digits = value.replaceAll("\\p{Zs}", "");
        try {
            int price = Integer.parseInt(digits);
            return price > 0 ? price : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String required(String text) {
        return text == null || text.isBlank() || "-".equals(text.trim()) ? null : text.trim();
    }

    public boolean isSubmit(String text) {
        String lower = text == null ? "" : text.trim().toLowerCase();
        if (lower.equals("так") || lower.equals("та") || lower.equals("да") || lower.equals("отправить")
                || lower.equals("надіслати") || lower.equals("відправити") || lower.equals("відправ") || lower.equals("odeslat")) return true;
        String normalized = normalize(text);
        return normalized.equals("tak") || normalized.equals("ta") || normalized.equals("yes") || normalized.equals("y")
                || normalized.equals("da") || normalized.equals("ano") || normalized.equals("ok") || normalized.equals("send")
                || normalized.equals("submit") || normalized.equals("nadislat") || normalized.equals("vidpravyty")
                || normalized.equals("odeslat") || normalized.equals("otpravit");
    }

    public boolean isCancel(String text) {
        String lower = text == null ? "" : text.trim().toLowerCase();
        if (lower.equals("ні") || lower.equals("нет") || lower.equals("скасувати") || lower.equals("отмена")
                || lower.equals("отменить") || lower.equals("zrušit") || lower.equals("zrusit")) return true;
        String normalized = normalize(text);
        return normalized.equals("ni") || normalized.equals("no") || normalized.equals("ne") || normalized.equals("net")
                || normalized.equals("cancel") || normalized.equals("skasuvaty") || normalized.equals("otmena");
    }

    private String normalize(String value) {
        if (value == null) return "";
        String noAccents = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase().replaceAll("[^a-z0-9]+", "");
    }
}
