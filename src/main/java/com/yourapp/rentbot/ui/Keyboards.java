package com.yourapp.rentbot.ui;

import com.yourapp.rentbot.domain.Region;
import com.yourapp.rentbot.domain.RegionGroup;
import com.yourapp.rentbot.i18n.Language;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class Keyboards {

    public static InlineKeyboardMarkup onboardingKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "🔍 Начать поиск";
                    case CZ -> "🔍 Začít hledání";
                    case EN -> "🔍 Start search";
                    default -> "🔍 Почати пошук";
                })
                .callbackData("ONBOARDING:START")
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup regionsEntryKeyboard(List<Region> popularRegions, Language lang) {
        List<Region> sorted = new ArrayList<>(popularRegions);
        sorted.sort(Comparator.comparing(Region::getTitle));

        List<InlineKeyboardRow> rows = new ArrayList<>();

        for (int i = 0; i < sorted.size(); i += 2) {
            InlineKeyboardRow row = new InlineKeyboardRow();

            Region first = sorted.get(i);
            row.add(button(first.getTitle(), "REGION:" + first.getCode()));

            if (i + 1 < sorted.size()) {
                Region second = sorted.get(i + 1);
                row.add(button(second.getTitle(), "REGION:" + second.getCode()));
            }

            rows.add(row);
        }

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "📍 Другие города";
                    case CZ -> "📍 Další města";
                    case EN -> "📍 Other cities";
                    default -> "📍 Інші міста";
                }, "REGION:OTHER")
        ));

        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    public static InlineKeyboardMarkup regionsKeyboard(List<Region> regions) {
        List<Region> sorted = new ArrayList<>(regions);
        sorted.sort(Comparator.comparing(Region::getTitle));

        List<InlineKeyboardRow> rows = new ArrayList<>();

        for (int i = 0; i < sorted.size(); i += 2) {
            InlineKeyboardRow row = new InlineKeyboardRow();

            Region first = sorted.get(i);
            row.add(InlineKeyboardButton.builder()
                    .text(first.getTitle())
                    .callbackData("REGION:" + first.getCode())
                    .build());

            if (i + 1 < sorted.size()) {
                Region second = sorted.get(i + 1);
                row.add(InlineKeyboardButton.builder()
                        .text(second.getTitle())
                        .callbackData("REGION:" + second.getCode())
                        .build());
            }

            rows.add(row);
        }

        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    public static InlineKeyboardMarkup regionGroupsKeyboard(List<RegionGroup> groups, Language lang) {
        List<RegionGroup> sorted = sortedRegionGroups(groups);

        List<InlineKeyboardRow> rows = new ArrayList<>();

        for (RegionGroup g : sorted) {
            rows.add(new InlineKeyboardRow(
                    InlineKeyboardButton.builder()
                            .text(g.getTitle())
                            .callbackData("GROUP:" + g.getCode())
                            .build()
            ));
        }

        rows.add(setupBack(lang, "DISTRICT_GROUP"));
        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    private static InlineKeyboardRow setupBack(Language lang, String step) {
        return new InlineKeyboardRow(button(switch (lang) {
            case EN -> "⬅️ Back";
            case CZ -> "⬅️ Zpět";
            case UA, RU -> "⬅️ Назад";
        }, "SETUP:BACK:" + step));
    }

    private static int prahaGroupOrder(String code) {
        return switch (code) {
            case "PRAHA_ALL" -> 0;
            case "PRAHA_1_3" -> 1;
            case "PRAHA_4_6" -> 2;
            case "PRAHA_7_10" -> 3;
            case "PRAHA_11_15" -> 4;
            case "PRAHA_16_18" -> 5;
            case "PRAHA_19_22" -> 6;
            default -> 100;
        };
    }

    public static InlineKeyboardMarkup layoutKeyboard(Language lang) {
        List<InlineKeyboardRow> rows = new ArrayList<>();

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "🚪 Комната / подселение";
                    case CZ -> "🚪 Pokoj / spolubydlení";
                    case EN -> "🚪 Room / shared housing";
                    default -> "🚪 Кімната / співжитло";
                }, "LAYOUT:ROOM")
        ));

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "🏠 1+kk / 1+1";
                    case CZ -> "🏠 1+kk / 1+1";
                    case EN -> "🏠 1+kk / 1+1";
                    default -> "🏠 1+kk / 1+1";
                }, "LAYOUT:1"),
                button(switch (lang) {
                    case RU -> "🏠 2+kk / 2+1";
                    case CZ -> "🏠 2+kk / 2+1";
                    case EN -> "🏠 2+kk / 2+1";
                    default -> "🏠 2+kk / 2+1";
                }, "LAYOUT:2")
        ));

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "🏠 3+kk / 3+1";
                    case CZ -> "🏠 3+kk / 3+1";
                    case EN -> "🏠 3+kk / 3+1";
                    default -> "🏠 3+kk / 3+1";
                }, "LAYOUT:3"),
                button(switch (lang) {
                    case RU -> "🏠 4+ и больше";
                    case CZ -> "🏠 4+ a více";
                    case EN -> "🏠 4+ and more";
                    default -> "🏠 4+ і більше";
                }, "LAYOUT:4")
        ));

        rows.add(setupBack(lang, "LAYOUT"));
        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    public static InlineKeyboardMarkup priceKeyboard(Language lang) {
        List<InlineKeyboardRow> rows = new ArrayList<>();

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "Без лимита";
                    case CZ -> "Bez limitu";
                    case EN -> "No limit";
                    default -> "Без ліміту";
                }, "PRICE:0")
        ));

        rows.add(new InlineKeyboardRow(
                button("15 000 Kč", "PRICE:15000"),
                button("18 000 Kč", "PRICE:18000")
        ));

        rows.add(new InlineKeyboardRow(
                button("20 000 Kč", "PRICE:20000"),
                button("25 000 Kč", "PRICE:25000")
        ));

        rows.add(new InlineKeyboardRow(
                button("30 000 Kč", "PRICE:30000")
        ));

        rows.add(setupBack(lang, "MAX_PRICE"));
        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    public static ReplyKeyboardMarkup persistentNavKeyboard(Language lang) {
        KeyboardRow search = new KeyboardRow();
        search.add(newListingsLabel(lang));
        search.add(mySearchLabel(lang));

        KeyboardRow navigation = new KeyboardRow();
        navigation.add(favoritesLabel(lang));
        navigation.add(moreMenuLabel(lang));

        return ReplyKeyboardMarkup.builder()
                .keyboard(List.of(search, navigation))
                .resizeKeyboard(true)
                .build();
    }

    private static String newListingsLabel(Language lang) {
        return switch (lang) {
            case RU -> "🔍 Новые квартиры";
            case CZ -> "🔍 Nové byty";
            case EN -> "🔍 New listings";
            default -> "🔍 Нові квартири";
        };
    }

    private static String mySearchLabel(Language lang) {
        return switch (lang) {
            case RU -> "📋 Мой поиск";
            case CZ -> "📋 Moje hledání";
            case EN -> "📋 My search";
            default -> "📋 Мій пошук";
        };
    }

    private static String favoritesLabel(Language lang) {
        return switch (lang) {
            case RU -> "⭐ Избранное";
            case CZ -> "⭐ Oblíbené";
            case EN -> "⭐ Favorites";
            default -> "⭐ Обране";
        };
    }

    public static String moreMenuLabel(Language lang) {
        return switch (lang) {
            case RU -> "⋯ Ещё";
            case CZ -> "⋯ Více";
            case EN -> "⋯ More";
            default -> "⋯ Ще";
        };
    }

    public static InlineKeyboardMarkup moreMenuKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "🏠 Добавить жильё";
                    case CZ -> "🏠 Přidat bydlení";
                    case EN -> "🏠 Add listing";
                    default -> "🏠 Додати житло";
                }, "MENU:ADD_LISTING")),
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "💎 Премиум";
                    case CZ, EN -> "💎 Premium";
                    default -> "💎 Преміум";
                }, "MENU:PREMIUM")),
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "🤝 Другие сервисы";
                    case CZ -> "🤝 Další služby";
                    case EN -> "🤝 Other services";
                    default -> "🤝 Інші сервіси";
                }, "MENU:SERVICES")),
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "🌐 Язык / Language";
                    case CZ -> "🌐 Jazyk / Language";
                    case EN -> "🌐 Language";
                    default -> "🌐 Мова / Language";
                }, "MENU:LANGUAGE")),
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "💙 Поддержать бота";
                    case CZ -> "💙 Podpořit bota";
                    case EN -> "💙 Support the bot";
                    default -> "💙 Підтримати бота";
                }, "MENU:SUPPORT")),
                new InlineKeyboardRow(shareBotButton(lang))
        )).build();
    }

    public static InlineKeyboardMarkup withSearchCancel(InlineKeyboardMarkup choices, Language lang) {
        return withSearchCancel(choices, lang, "PREMIUM:CANCEL_EDIT");
    }

    public static InlineKeyboardMarkup mainSearchEdit(InlineKeyboardMarkup choices, Language lang) {
        var rows = new ArrayList<InlineKeyboardRow>();
        for (var row : choices.getKeyboard()) {
            var buttons = new InlineKeyboardRow();
            for (var choice : row) buttons.add(button(choice.getText(), "MAIN:" + choice.getCallbackData()));
            rows.add(buttons);
        }
        return withSearchCancel(InlineKeyboardMarkup.builder().keyboard(rows).build(), lang, "MAIN:CANCEL");
    }

    private static InlineKeyboardMarkup withSearchCancel(InlineKeyboardMarkup choices, Language lang, String cancel) {
        var rows = new ArrayList<>(choices.getKeyboard());
        rows.add(new InlineKeyboardRow(button(switch (lang) {
            case RU -> "↩️ Отмена";
            case CZ -> "↩️ Zrušit";
            case EN -> "↩️ Cancel";
            default -> "↩️ Скасувати";
        }, cancel)));
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    public static InlineKeyboardMarkup premiumRegionsKeyboard(List<Region> regions) {
        List<InlineKeyboardRow> rows = new ArrayList<>();
        List<Region> sorted = new ArrayList<>(regions);
        sorted.sort(Comparator.comparing(Region::getTitle));
        for (int i = 0; i < sorted.size(); i += 2) {
            InlineKeyboardRow row = new InlineKeyboardRow();
            row.add(button(sorted.get(i).getTitle(), "PREMIUM:REGION:" + sorted.get(i).getCode()));
            if (i + 1 < sorted.size()) row.add(button(sorted.get(i + 1).getTitle(), "PREMIUM:REGION:" + sorted.get(i + 1).getCode()));
            rows.add(row);
        }
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    public static InlineKeyboardMarkup premiumRegionGroupsKeyboard(List<RegionGroup> groups) {
        List<InlineKeyboardRow> rows = new ArrayList<>();
        for (RegionGroup group : sortedRegionGroups(groups)) {
            rows.add(new InlineKeyboardRow(button(group.getTitle(), "PREMIUM:GROUP:" + group.getCode())));
        }
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    private static List<RegionGroup> sortedRegionGroups(List<RegionGroup> groups) {
        List<RegionGroup> sorted = new ArrayList<>(groups);
        sorted.sort((a, b) -> {
            int leftOrder = regionGroupOrder(a.getCode());
            int rightOrder = regionGroupOrder(b.getCode());
            if (leftOrder != rightOrder) return Integer.compare(leftOrder, rightOrder);
            return a.getTitle().compareToIgnoreCase(b.getTitle());
        });
        return sorted;
    }

    private static int regionGroupOrder(String code) {
        if (code != null && code.startsWith("BRNO_")) {
            return switch (code) {
                case "BRNO_ALL" -> 0;
                case "BRNO_CENTER" -> 1;
                case "BRNO_NORTH" -> 2;
                case "BRNO_EAST" -> 3;
                case "BRNO_SOUTH" -> 4;
                case "BRNO_WEST" -> 5;
                default -> 100;
            };
        }
        return prahaGroupOrder(code);
    }

    public static InlineKeyboardMarkup searchesKeyboard(boolean secondSearchConfigured, Language lang) {
        InlineKeyboardRow main = new InlineKeyboardRow(button(switch (lang) {
            case RU -> "1️⃣ Основной поиск";
            case CZ -> "1️⃣ Hlavní hledání";
            case EN -> "1️⃣ Main search";
            default -> "1️⃣ Основний пошук";
        }, "SEARCH:MAIN"));
        InlineKeyboardRow premium = new InlineKeyboardRow(button(switch (lang) {
            case RU -> secondSearchConfigured ? "2️⃣ Premium-поиск" : "➕ Настроить Premium-поиск";
            case CZ -> secondSearchConfigured ? "2️⃣ Premium hledání" : "➕ Nastavit Premium hledání";
            case EN -> secondSearchConfigured ? "2️⃣ Premium search" : "➕ Set up Premium search";
            default -> secondSearchConfigured ? "2️⃣ Premium-пошук" : "➕ Налаштувати Premium-пошук";
        }, secondSearchConfigured ? "SEARCH:PREMIUM" : "PREMIUM:SETUP"));
        return InlineKeyboardMarkup.builder().keyboard(List.of(main, premium)).build();
    }

    public static InlineKeyboardMarkup premiumSearchActionsKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "✏️ Изменить Premium-поиск";
                    case CZ -> "✏️ Změnit Premium hledání";
                    case EN -> "✏️ Edit Premium search";
                    default -> "✏️ Змінити Premium-пошук";
                }, "PREMIUM:SETUP")),
                new InlineKeyboardRow(button(switch (lang) {
                    case RU -> "↩️ Все поиски";
                    case CZ -> "↩️ Všechna hledání";
                    case EN -> "↩️ All searches";
                    default -> "↩️ Усі пошуки";
                }, "SEARCH:LIST"))
        )).build();
    }

    public static InlineKeyboardMarkup premiumLayoutKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button("🚪 " + switch (lang) { case RU -> "Комната"; case CZ -> "Pokoj"; case EN -> "Room"; default -> "Кімната"; }, "PREMIUM:LAYOUT:ROOM")),
                new InlineKeyboardRow(button("🏠 1+kk / 1+1", "PREMIUM:LAYOUT:1"), button("🏠 2+kk / 2+1", "PREMIUM:LAYOUT:2")),
                new InlineKeyboardRow(button("🏠 3+kk / 3+1", "PREMIUM:LAYOUT:3"), button("🏠 4+", "PREMIUM:LAYOUT:4"))
        )).build();
    }

    public static InlineKeyboardMarkup premiumPriceKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button(switch (lang) { case RU -> "Без лимита"; case CZ -> "Bez limitu"; case EN -> "No limit"; default -> "Без ліміту"; }, "PREMIUM:PRICE:0")),
                new InlineKeyboardRow(button("15 000 Kč", "PREMIUM:PRICE:15000"), button("18 000 Kč", "PREMIUM:PRICE:18000")),
                new InlineKeyboardRow(button("20 000 Kč", "PREMIUM:PRICE:20000"), button("25 000 Kč", "PREMIUM:PRICE:25000")),
                new InlineKeyboardRow(button("30 000 Kč", "PREMIUM:PRICE:30000"))
        )).build();
    }

    public static InlineKeyboardMarkup premiumActiveKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(button(switch (lang) {
            case RU -> "➕ Настроить второй поиск";
            case CZ -> "➕ Nastavit druhé hledání";
            case EN -> "➕ Set up second search";
            default -> "➕ Налаштувати другий пошук";
        }, "PREMIUM:SETUP")))).build();
    }

    public static InlineKeyboardMarkup transferActions(Language lang, long id) {
        String paid = switch (lang) {
            case RU -> "Я оплатил"; case UA -> "Я сплатив"; case CZ -> "Zaplaceno"; case EN -> "I paid";
        };
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button("✅ " + paid, "BANK:PAID:" + id)),
                new InlineKeyboardRow(button("⬅️", "BANK:OPEN")))).build();
    }

    public static InlineKeyboardMarkup paymentChoices(List<String> methods, com.yourapp.rentbot.service.PremiumViewService view) {
        var rows = new ArrayList<InlineKeyboardRow>();
        for (String method : methods) rows.add(new InlineKeyboardRow(
                button(view.paymentMethodTitle(method) + " · 99 Kč", "BANK:METHOD:" + method)));
        rows.add(new InlineKeyboardRow(button("⭐ Telegram Stars · " + view.STARS, "PREMIUM:STARS")));
        rows.add(new InlineKeyboardRow(button("⬅️ Premium", "PREMIUM:REQUEST")));
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    public static InlineKeyboardMarkup premiumPaymentMethodsKeyboard(Language lang) {
        return premiumPaymentMethodsKeyboard(lang, List.of(), new com.yourapp.rentbot.service.PremiumViewService());
    }

    public static InlineKeyboardMarkup premiumPaymentMethodsKeyboard(Language lang, List<String> methods,
            com.yourapp.rentbot.service.PremiumViewService view) {
        String pay = switch (lang) {
            case RU -> "Оплатить";
            case UA -> "Сплатити";
            case CZ -> "Zaplatit";
            case EN -> "Pay";
        };
        String stars = switch (lang) {
            case UA -> "⭐ Як придбати зірки?";
            case RU -> "⭐ Как купить звёзды?";
            case CZ -> "⭐ Jak koupit hvězdy?";
            case EN -> "⭐ How to buy Stars";
        };
        String support = switch (lang) {
            case UA -> "💬 Допомога з оплатою";
            case RU -> "💬 Помощь с оплатой";
            case CZ -> "💬 Pomoc s platbou";
            case EN -> "💬 Payment help";
        };
        var rows = new ArrayList<InlineKeyboardRow>();
        rows.add(new InlineKeyboardRow(button(pay + " " + com.yourapp.rentbot.service.PremiumViewService.STARS + " ⭐", "PREMIUM:STARS")));
        for (String method : methods) {
            rows.add(new InlineKeyboardRow(button(view.paymentMethodTitle(method) + " · 99 Kč", "BANK:METHOD:" + method)));
        }
        rows.add(new InlineKeyboardRow(button(stars, "PREMIUM:STARS_HELP")));
        rows.add(new InlineKeyboardRow(button(support, "PREMIUM:SUPPORT")));
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    public static InlineKeyboardMarkup premiumPaymentAdminKeyboard(long requestId) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(
                button("✅ Активувати на 30 днів", "PREMIUM:PAYMENT_APPROVE:" + requestId),
                button("❌ Відхилити", "PREMIUM:PAYMENT_REJECT:" + requestId)
        ))).build();
    }

    public static InlineKeyboardMarkup premiumRenewalKeyboard(Language lang) {
        String text = switch (lang) {
            case RU -> "💳 Продлить Premium";
            case CZ -> "💳 Prodloužit Premium";
            case EN -> "💳 Renew Premium";
            default -> "💳 Продовжити Premium";
        };
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(button(text, "PREMIUM:PAY")))).build();
    }

    public static InlineKeyboardMarkup premiumOverviewKeyboard(Language lang) {
        String searches = switch (lang) {
            case RU -> "🔎 Управлять поисками";
            case CZ -> "🔎 Spravovat hledání";
            case EN -> "🔎 Manage searches";
            default -> "🔎 Керувати пошуками";
        };
        String renew = switch (lang) {
            case RU -> "💳 Продлить Premium";
            case CZ -> "💳 Prodloužit Premium";
            case EN -> "💳 Renew Premium";
            default -> "💳 Продовжити Premium";
        };
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button(searches, "PREMIUM:MANAGE_SEARCHES")),
                new InlineKeyboardRow(button(renew, "PREMIUM:PAY"))
        )).build();
    }

    public static InlineKeyboardMarkup mainMenuKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(
                new InlineKeyboardRow(button(newListingsLabel(lang), "MENU:NEW"),
                        button(mySearchLabel(lang), "MENU:FILTER")),
                new InlineKeyboardRow(button(favoritesLabel(lang), "MENU:FAVORITES"),
                        button(moreMenuLabel(lang), "MENU:MORE"))
        )).build();
    }

    public static InlineKeyboardMarkup editFilterKeyboard(boolean hasDistricts, Language lang) {
        List<InlineKeyboardRow> rows = new ArrayList<>();

        InlineKeyboardRow locationRow = new InlineKeyboardRow();
        locationRow.add(button(switch (lang) {
            case RU -> "🏙 Город";
            case CZ -> "🏙 Město";
            case EN -> "🏙 City";
            default -> "🏙 Місто";
        }, "EDIT:CITY"));
        if (hasDistricts) {
            locationRow.add(button(switch (lang) {
                case RU -> "📍 Район";
                case CZ -> "📍 Oblast";
                case EN -> "📍 District";
                default -> "📍 Район";
            }, "EDIT:DISTRICT"));
        }
        rows.add(locationRow);

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "🏠 Тип";
                    case CZ -> "🏠 Typ";
                    case EN -> "🏠 Type";
                    default -> "🏠 Тип";
                }, "EDIT:LAYOUT"),
                button(switch (lang) {
                    case RU -> "💰 Цена";
                    case CZ -> "💰 Cena";
                    case EN -> "💰 Price";
                    default -> "💰 Ціна";
                }, "EDIT:PRICE")
        ));

        rows.add(new InlineKeyboardRow(
                button(switch (lang) {
                    case RU -> "🔄 Начать поиск заново";
                    case CZ -> "🔄 Začít hledání znovu";
                    case EN -> "🔄 Start search again";
                    default -> "🔄 Почати пошук заново";
                }, "CONFIRM:RESET"),
                button(switch (lang) {
                    case RU -> "⛔ Остановить";
                    case CZ -> "⛔ Zastavit";
                    case EN -> "⛔ Stop";
                    default -> "⛔ Зупинити";
                }, "MENU:STOP")
        ));

        return InlineKeyboardMarkup.builder()
                .keyboard(rows)
                .build();
    }

    public static InlineKeyboardMarkup filterActionsKeyboard(Language lang) {
        return filterActionsKeyboard(lang, null);
    }

    public static InlineKeyboardMarkup filterActionsKeyboard(Language lang, String resumeAction) {
        InlineKeyboardRow row1 = new InlineKeyboardRow();
        row1.add(button(switch (lang) {
            case RU -> "🔄 Начать поиск заново";
            case CZ -> "🔄 Začít hledání znovu";
            case EN -> "🔄 Start search again";
            default -> "🔄 Почати пошук заново";
        }, "CONFIRM:RESET"));

        if (resumeAction != null) row1.add(resumeButton(lang, resumeAction));
        else row1.add(button(switch (lang) {
            case RU -> "⛔ Остановить";
            case CZ -> "⛔ Zastavit";
            case EN -> "⛔ Stop";
            default -> "⛔ Зупинити";
        }, "MENU:STOP"));

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(button(switch (lang) {
            case RU -> "✏️ Изменить параметры";
            case CZ -> "✏️ Změnit parametry";
            case EN -> "✏️ Change parameters";
            default -> "✏️ Змінити параметри";
        }, "EDIT:FILTER"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2))
                .build();
    }

    public static InlineKeyboardMarkup freeSearchActionsKeyboard(Language lang) {
        return freeSearchActionsKeyboard(lang, null);
    }

    public static InlineKeyboardMarkup freeSearchActionsKeyboard(Language lang, String resumeAction) {
        List<InlineKeyboardRow> rows = new ArrayList<>(filterActionsKeyboard(lang, resumeAction).getKeyboard());
        rows.add(new InlineKeyboardRow(button(switch (lang) {
            case RU -> "💎 Второй поиск — подробнее";
            case CZ -> "💎 Druhé hledání — více informací";
            case EN -> "💎 Second search — learn more";
            default -> "💎 Другий пошук — докладніше";
        }, "PREMIUM:SEARCH_INFO")));
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }

    public static InlineKeyboardMarkup stopConfirmationKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(button(switch (lang) {
            case RU -> "✅ Да, остановить";
            case CZ -> "✅ Ano, zastavit";
            case EN -> "✅ Yes, stop";
            default -> "✅ Так, зупинити";
        }, "STOP:CONFIRM"));
        row.add(button(switch (lang) {
            case RU -> "↩️ Отмена";
            case CZ -> "↩️ Zrušit";
            case EN -> "↩️ Cancel";
            default -> "↩️ Скасувати";
        }, "STOP:CANCEL"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup reactivationKeyboard(Language lang) {
        InlineKeyboardRow row1 = new InlineKeyboardRow();
        row1.add(button(switch (lang) {
            case RU -> "🔄 Обновить фильтр";
            case CZ -> "🔄 Upravit filtr";
            case EN -> "🔄 Update filter";
            default -> "🔄 Оновити фільтр";
        }, "EDIT:FILTER"));

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(button(switch (lang) {
            case RU -> "📋 Мой поиск";
            case CZ -> "📋 Moje hledání";
            case EN -> "📋 My search";
            default -> "📋 Мій пошук";
        }, "CONFIRM:SHOW"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2))
                .build();
    }

    public static InlineKeyboardMarkup searchStatusKeyboard(Language lang) {
        InlineKeyboardRow view = new InlineKeyboardRow(button(switch (lang) {
            case RU -> "📋 Посмотреть мой поиск";
            case CZ -> "📋 Zobrazit moje hledání";
            case EN -> "📋 View my search";
            default -> "📋 Переглянути мій пошук";
        }, "STATUS:VIEW"));

        InlineKeyboardRow edit = new InlineKeyboardRow(button(switch (lang) {
            case RU -> "✏️ Изменить параметры";
            case CZ -> "✏️ Upravit parametry";
            case EN -> "✏️ Change parameters";
            default -> "✏️ Змінити параметри";
        }, "STATUS:EDIT"));

        return InlineKeyboardMarkup.builder().keyboard(List.of(view, edit)).build();
    }

    public static InlineKeyboardMarkup inactiveReactivationKeyboard(Language lang) {
        return inactiveReactivationKeyboard(lang, "REACTIVATE:RESUME");
    }

    public static InlineKeyboardMarkup inactiveReactivationKeyboard(Language lang, String action) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(resumeButton(lang, action)))).build();
    }

    private static InlineKeyboardButton resumeButton(Language lang, String action) {
        return button(switch (lang) {
            case RU -> "▶️ Восстановить мой поиск";
            case CZ -> "▶️ Obnovit moje hledání";
            case EN -> "▶️ Resume my search";
            default -> "▶️ Відновити мій пошук";
        }, action);
    }

    private static InlineKeyboardButton shareBotButton(Language lang) {
        String text = switch (lang) {
            case RU -> "Ищете жильё в Чехии? Выберите город и бюджет, и бот пришлёт новые объявления.";
            case CZ -> "Hledáte bydlení v Česku? Zvolte město a rozpočet a bot vám pošle nové nabídky.";
            case EN -> "Looking for a rental in Czechia? Choose a city and budget to get new listings.";
            case UA -> "Шукаєте житло в Чехії? Оберіть місто й бюджет, і бот надсилатиме нові оголошення.";
        };
        return InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "📤 Поделиться ботом";
                    case CZ -> "📤 Sdílet bota";
                    case EN -> "📤 Share bot";
                    case UA -> "📤 Поділитися ботом";
                })
                .url("https://t.me/share/url?url=https%3A%2F%2Ft.me%2FzhytloCZ_bot%3Fstart%3Dshare&text="
                        + java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8))
                .build();
    }

    public static InlineKeyboardMarkup shareBotKeyboard(Language lang) {
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(shareBotButton(lang)))).build();
    }

    public static InlineKeyboardMarkup milestone1500Keyboard(Language lang) {
        InlineKeyboardRow row1 = new InlineKeyboardRow(shareBotButton(lang));

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(button(switch (lang) {
            case RU -> "💙 Поддержать проект";
            case CZ -> "💙 Podpořit projekt";
            case EN -> "💙 Support project";
            default -> "💙 Підтримати проєкт";
        }, "SERVICE:SUPPORT"));

        InlineKeyboardRow row3 = new InlineKeyboardRow();
        row3.add(button(switch (lang) {
            case RU -> "💎 Premium";
            case CZ -> "💎 Premium";
            case EN -> "💎 Premium";
            default -> "💎 Преміум";
        }, "SERVICE:NO_AGENT"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2, row3))
                .build();
    }

    public static InlineKeyboardMarkup languageKeyboard() {
        InlineKeyboardRow row1 = new InlineKeyboardRow();
        row1.add(InlineKeyboardButton.builder()
                .text("🇺🇦 Українська")
                .callbackData("LANG:UA")
                .build());
        row1.add(InlineKeyboardButton.builder()
                .text("🇷🇺 Русский")
                .callbackData("LANG:RU")
                .build());

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(InlineKeyboardButton.builder()
                .text("🇨🇿 Čeština")
                .callbackData("LANG:CZ")
                .build());
        row2.add(InlineKeyboardButton.builder()
                .text("🇬🇧 English")
                .callbackData("LANG:EN")
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2))
                .build();
    }

    private static InlineKeyboardButton button(String text, String data) {
        return InlineKeyboardButton.builder()
                .text(text)
                .callbackData(data)
                .build();
    }

    private static InlineKeyboardRow listingAction(String link, Language lang) {
        if (link != null && link.startsWith("owner:")) {
            String label = switch (lang) {
                case UA -> "📋 Опис і контакт власника";
                case RU -> "📋 Описание и контакт владельца";
                case CZ -> "📋 Popis a kontakt na majitele";
                case EN -> "📋 Description and owner contact";
            };
            return new InlineKeyboardRow(button(label, "LISTING:OWNER:" + link.substring("owner:".length())));
        }
        if (link == null || !link.matches("(?i)https?://.+")) {
            link = "https://t.me/zhytloCZ_bot";
        }
        InlineKeyboardRow row1 = new InlineKeyboardRow();
        row1.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "🔗 Открыть объявление";
                    case CZ -> "🔗 Otevřít inzerát";
                    case EN -> "🔗 Open listing";
                    default -> "🔗 Відкрити оголошення";
                })
                .url(link)
                .build());

        return row1;
    }

    public static InlineKeyboardMarkup listingKeyboard(String token, String link, Language lang) {
        InlineKeyboardRow row1 = listingAction(link, lang);

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "⭐ В избранное";
                    case CZ -> "⭐ Do oblíbených";
                    case EN -> "⭐ Add to favorites";
                    default -> "⭐ В обране";
                })
                .callbackData("FAV:ADD:" + token)
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2))
                .build();
    }

    public static InlineKeyboardMarkup favoriteKeyboard(Long favoriteId, String link, Language lang) {
        InlineKeyboardRow row1 = listingAction(link, lang);

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "❌ Убрать из избранного";
                    case CZ -> "❌ Odebrat z oblíbených";
                    case EN -> "❌ Remove from favorites";
                    default -> "❌ Прибрати з обраного";
                })
                .callbackData("FAV:REMOVE:ID:" + favoriteId)
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2))
                .build();
    }

    public static InlineKeyboardMarkup servicesInlineKeyboard(Language lang) {
        InlineKeyboardRow row1 = new InlineKeyboardRow();
        row1.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "🚗 Поиск авто";
                    case CZ -> "🚗 Hledání auta";
                    case EN -> "🚗 Car search";
                    default -> "🚗 Пошук авто";
                })
                .url("https://t.me/CarRadarCZ_bot")
                .build());

        InlineKeyboardRow row2 = new InlineKeyboardRow();
        row2.add(button(switch (lang) {
            case RU -> "🇺🇦 Запись в ДП Документ";
            case CZ -> "🇺🇦 Rezervace DP Dokument";
            case EN -> "🇺🇦 DP Document appointments";
            default -> "🇺🇦 Запис у ДП Документ";
        }, "SERVICE:DP_DOCUMENT"));

        InlineKeyboardRow row3 = new InlineKeyboardRow();
        row3.add(button(switch (lang) {
            case RU -> "💙 Поддержать проект";
            case CZ -> "💙 Podpořit projekt";
            case EN -> "💙 Support project";
            default -> "💙 Підтримати проєкт";
        }, "SERVICE:SUPPORT"));

        InlineKeyboardRow row4 = new InlineKeyboardRow();
        row4.add(button(switch (lang) {
            case RU -> "🏘 Поиск недвижимости";
            case CZ -> "🏘 Hledání nemovitostí";
            case EN -> "🏘 Real estate search";
            default -> "🏘 Пошук нерухомості";
        }, "SERVICE:REAL_ESTATE"));

        InlineKeyboardRow row5 = new InlineKeyboardRow();
        row5.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "📝 Помощь с оформлением аренды";
                    case CZ -> "📝 Pomoc s nájemní smlouvou";
                    case EN -> "📝 Help with rental paperwork";
                    default -> "📝 Допомога з оформленням оренди";
                })
                .url("https://t.me/evzen_cz")
                .build());

        InlineKeyboardRow row6 = new InlineKeyboardRow();
        row6.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "💬 Связаться с автором";
                    case CZ -> "💬 Kontaktovat autora";
                    case EN -> "💬 Contact the author";
                    default -> "💬 Зв'язатися з автором";
                })
                .url("https://t.me/evzen_cz")
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row1, row2, row3, row4, row5, row6))
                .build();
    }

    public static InlineKeyboardMarkup dpDocumentKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "📲 Открыть канал";
                    case CZ -> "📲 Otevřít kanál";
                    case EN -> "📲 Open channel";
                    default -> "📲 Відкрити канал";
                })
                .url("https://t.me/dpdoc_prague")
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup authorContactKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "💬 Связаться с автором";
                    case CZ -> "💬 Kontaktovat autora";
                    case EN -> "💬 Contact the author";
                    default -> "💬 Зв'язатися з автором";
                })
                .url("https://t.me/evzen_cz")
                .build());

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup supportKeyboard(Language lang) {
        InlineKeyboardRow raiffeisen = new InlineKeyboardRow();
        raiffeisen.add(button(switch (lang) {
            case RU -> "💙 Поддержать от 50 Kč · Raiffeisen";
            case CZ -> "💙 Podpořit od 50 Kč · Raiffeisen";
            case EN -> "💙 Support from 50 Kč · Raiffeisen";
            default -> "💙 Підтримати від 50 Kč · Raiffeisen";
        }, "SUPPORT:RAIFFEISEN"));

        InlineKeyboardRow privatBank = new InlineKeyboardRow();
        privatBank.add(button("PrivatBank", "SUPPORT:PRIVATBANK"));

        InlineKeyboardRow paypal = new InlineKeyboardRow();
        paypal.add(button("PayPal", "SUPPORT:PAYPAL"));

        InlineKeyboardRow revolut = new InlineKeyboardRow();
        revolut.add(button("Revolut", "SUPPORT:REVOLUT"));

        InlineKeyboardRow back = new InlineKeyboardRow();
        back.add(button(switch (lang) {
            case RU -> "⬅️ Сервисы";
            case CZ -> "⬅️ Služby";
            case EN -> "⬅️ Services";
            default -> "⬅️ Сервіси";
        }, "SUPPORT:BACK"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(raiffeisen, privatBank, paypal, revolut, back))
                .build();
    }

    public static InlineKeyboardMarkup supportPaymentKeyboard(String paymentMethod, String url, Language lang) {
        InlineKeyboardRow open = new InlineKeyboardRow();
        open.add(InlineKeyboardButton.builder()
                .text(switch (lang) {
                    case RU -> "Открыть " + paymentMethod;
                    case CZ -> "Otevřít " + paymentMethod;
                    case EN -> "Open " + paymentMethod;
                    default -> "Відкрити " + paymentMethod;
                })
                .url(url)
                .build());

        InlineKeyboardRow back = new InlineKeyboardRow();
        back.add(button(switch (lang) {
            case RU -> "⬅️ Способы поддержки";
            case CZ -> "⬅️ Možnosti podpory";
            case EN -> "⬅️ Support options";
            default -> "⬅️ Способи підтримки";
        }, "SERVICE:SUPPORT"));

        return InlineKeyboardMarkup.builder().keyboard(List.of(open, back)).build();
    }

    public static InlineKeyboardMarkup supportPromptKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(button(switch (lang) {
            case RU -> "💙 Поддержать бота";
            case CZ -> "💙 Podpořit bota";
            case EN -> "💙 Support the bot";
            default -> "💙 Підтримати бота";
        }, "SERVICE:SUPPORT"));
        return InlineKeyboardMarkup.builder().keyboard(List.of(row)).build();
    }

    public static InlineKeyboardMarkup premiumContextualOfferKeyboard(Language lang) {
        String text = switch (lang) {
            case RU -> "💎 Сравнить условия и цены";
            case CZ -> "💎 Porovnat výhody a ceny";
            case EN -> "💎 Compare benefits and prices";
            default -> "💎 Порівняти умови й ціни";
        };
        return InlineKeyboardMarkup.builder().keyboard(List.of(new InlineKeyboardRow(
                button(text, "PREMIUM:CONTEXTUAL_OFFER")
        ))).build();
    }

    public static InlineKeyboardMarkup ownerListingConfirmKeyboard() {
        return ownerListingConfirmKeyboard(Language.UA);
    }

    public static InlineKeyboardMarkup ownerListingConfirmKeyboard(Language lang) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(button(switch (lang) {
            case RU -> "✅ Отправить";
            case CZ -> "✅ Odeslat";
            case EN -> "✅ Send";
            default -> "✅ Надіслати";
        }, "OWNER:SUBMIT"));
        row.add(button(switch (lang) {
            case RU -> "❌ Отменить";
            case CZ -> "❌ Zrušit";
            case EN -> "❌ Cancel";
            default -> "❌ Скасувати";
        }, "OWNER:CANCEL"));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup ownerListingModerationKeyboard(Long listingId) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(button("✅ Опублікувати", "OWNER:APPROVE:" + listingId));
        row.add(button("❌ Відхилити", "OWNER:REJECT:" + listingId));

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup ownerListingAdminKeyboard(Long listingId, boolean approved) {
        InlineKeyboardRow row = new InlineKeyboardRow();
        row.add(button("👁 Переглянути", "OWNER:VIEW:" + listingId));
        if (approved) {
            row.add(button("🗄 Приховати", "OWNER:ARCHIVE:" + listingId));
        }

        return InlineKeyboardMarkup.builder()
                .keyboard(List.of(row))
                .build();
    }

    public static InlineKeyboardMarkup listingPagerKeyboard(String token, String link, Language lang,
                                                           String pageId, int index, int total) {
        InlineKeyboardRow navigation = new InlineKeyboardRow();
        if (index > 0) navigation.add(button(switch (lang) {
                    case RU -> "⬅️ Назад";
                    case CZ -> "⬅️ Zpět";
                    case EN -> "⬅️ Back";
                    default -> "⬅️ Назад";
                }, "LISTING:PREV:" + pageId));
        if (index + 1 < total) navigation.add(button(switch (lang) {
                    case RU -> "Вперёд ➡️";
                    case CZ -> "Dále ➡️";
                    case EN -> "Next ➡️";
                    default -> "Далі ➡️";
                }, "LISTING:NEXT:" + pageId));

        List<InlineKeyboardRow> rows = new ArrayList<>(listingKeyboard(token, link, lang).getKeyboard());
        if (!navigation.isEmpty()) rows.add(navigation);
        return InlineKeyboardMarkup.builder().keyboard(rows).build();
    }
}
