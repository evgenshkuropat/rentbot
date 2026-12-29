package com.yourapp.rentbot.service;

import com.yourapp.rentbot.domain.PremiumSearch;
import com.yourapp.rentbot.i18n.Language;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
public class PremiumViewService {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("d.M.yyyy HH:mm")
            .withZone(ZoneId.of("Europe/Prague"));

    public String overview(Language lang, Instant premiumUntil) {
        long daysLeft = Math.max(0, java.time.Duration.between(Instant.now(), premiumUntil).toDays());
        String expiry = formatInstant(premiumUntil);
        return switch (lang) {
            case RU -> "💎 Ваш Premium активен\n\nДействует до: " + expiry + "\nОсталось дней: " + daysLeft + "\n\nВключено: два независимых поиска, приоритетная обработка, до 10 новых уведомлений за цикл и проверенные предложения от владельцев первыми.";
            case CZ -> "💎 Váš Premium je aktivní\n\nPlatí do: " + expiry + "\nZbývá dní: " + daysLeft + "\n\nZahrnuje: dvě nezávislá hledání, prioritní zpracování, až 10 nových upozornění za cyklus a ověřené nabídky od majitelů jako první.";
            case EN -> "💎 Your Premium is active\n\nValid until: " + expiry + "\nDays remaining: " + daysLeft + "\n\nIncluded: two independent searches, priority processing, up to 10 new alerts per cycle, and verified owner listings first.";
            default -> "💎 Ваш Premium активний\n\nДіє до: " + expiry + "\nЗалишилось днів: " + daysLeft + "\n\nВключено: два незалежні пошуки, пріоритетна обробка, до 10 нових сповіщень за цикл та перевірені пропозиції від власників першими.";
        };
    }

    public static final int STARS = 350;

    public String invoiceDescription(Language lang) {
        return switch (lang) {
            case RU -> "30 дней Premium. Два поиска, приоритетная обработка и до 10 уведомлений за цикл. Разовая оплата без автопродления.";
            case UA -> "30 днів Premium. Два пошуки, пріоритетна обробка й до 10 сповіщень за цикл. Разова оплата без автоподовження.";
            case CZ -> "Premium na 30 dní. Dvě hledání, přednostní zpracování a až 10 upozornění za cyklus. Jednorázová platba bez automatického prodloužení.";
            case EN -> "30 days of Premium. Two searches, priority processing and up to 10 alerts per cycle. One-time payment, no auto-renewal.";
        };
    }

    public String paymentIntro(Language lang) {
        String offer = switch (lang) {
            case UA -> """
                    💎 Premium · %d ⭐ за 30 днів

                    🔎 Два пошуки одночасно
                    Наприклад, шукайте однокімнатну квартиру в Празі та двокімнатну в Коліні з різними бюджетами.

                    ⚡ Пріоритетна обробка
                    У кожному циклі бот спочатку перевіряє пошуки Premium.

                    🏠 До 10 нових оголошень за цикл
                    У безкоштовному пошуку ліміт — 5.

                    🔑 Спочатку пропозиції від власників
                    Першими надсилаємо оголошення від підтверджених власників, потім ті, де є ознаки прямої оренди.

                    Разова оплата без автоподовження. Після оплати Premium активується одразу або продовжується на 30 днів.
                    """;
            case RU -> """
                    💎 Premium · %d ⭐ за 30 дней

                    🔎 Два поиска одновременно
                    Например, ищите однокомнатную квартиру в Праге и двухкомнатную в Колине с разными бюджетами.

                    ⚡ Приоритетная обработка
                    В каждом цикле бот сначала проверяет поиски Premium.

                    🏠 До 10 новых объявлений за цикл
                    В бесплатном поиске лимит — 5.

                    🔑 Сначала предложения от собственников
                    Первыми отправляем объявления от подтверждённых собственников, затем те, где есть признаки прямой аренды.

                    Разовая оплата без автопродления. После оплаты Premium активируется сразу или продлевается на 30 дней.
                    """;
            case CZ -> """
                    💎 Premium · %d ⭐ na 30 dní

                    🔎 Dvě hledání současně
                    Hledejte třeba malý byt v Praze a dvoupokojový v Kolíně. Pro každé město si nastavíte vlastní rozpočet.

                    ⚡ Přednostní zpracování
                    V každém cyklu bot nejprve zpracuje hledání uživatelů Premium.

                    🏠 Až 10 nových nabídek za cyklus
                    Bezplatná verze má limit 5 nabídek.

                    🔑 Přednost mají nabídky od majitelů
                    Nejprve posíláme nabídky ověřených majitelů, poté ty, které pravděpodobně nabízejí přímý pronájem.

                    Jednorázová platba bez automatického prodloužení. Po zaplacení se Premium ihned aktivuje nebo prodlouží o 30 dní.
                    """;
            case EN -> """
                    💎 Premium · %d ⭐ for 30 days

                    🔎 Two searches at once
                    Look for a studio in Prague and a two-room flat in Kolín, each with its own budget.

                    ⚡ Priority processing
                    The bot checks Premium searches first in each cycle.

                    🏠 Up to 10 new listings per cycle
                    The free plan has a limit of 5.

                    🔑 Owner listings first
                    We send listings from verified owners first, followed by offers that appear to be direct rentals.

                    One payment, no auto-renewal. Premium starts immediately after payment or extends your current plan by 30 days.
                    """;
        };
        String consent = switch (lang) {
            case UA -> "Натискаючи «Сплатити», ви приймаєте умови /terms.";
            case RU -> "Нажимая «Оплатить», вы принимаете условия /terms.";
            case CZ -> "Klepnutím na „Zaplatit“ souhlasíte s podmínkami /terms.";
            case EN -> "By tapping Pay, you agree to the terms in /terms.";
        };
        String comparison = switch (lang) {
            case UA -> "📊 FREE / PREMIUM\n🔎 Пошуки: 1 / 2\n🏠 Оголошення за цикл: до 5 / до 10";
            case RU -> "📊 FREE / PREMIUM\n🔎 Поиски: 1 / 2\n🏠 Объявления за цикл: до 5 / до 10";
            case CZ -> "📊 FREE / PREMIUM\n🔎 Hledání: 1 / 2\n🏠 Nabídky za cyklus: až 5 / až 10";
            case EN -> "📊 FREE / PREMIUM\n🔎 Searches: 1 / 2\n🏠 Listings per cycle: up to 5 / up to 10";
        };
        return offer.formatted(STARS).stripTrailing() + "\n\n" + comparison + "\n\n" + consent + "\n/paysupport";
    }

    public String starsHelp(Language lang) {
        return switch (lang) {
            case UA -> "⭐ Як поповнити баланс Telegram Stars?\n\nПридбайте зірки в Telegram через App Store або Google Play чи скористайтеся @PremiumBot, якщо він доступний.\n\nПісля поповнення поверніться сюди й натисніть «Сплатити».";
            case RU -> "⭐ Как пополнить баланс Telegram Stars?\n\nКупите звёзды в Telegram через App Store или Google Play либо воспользуйтесь @PremiumBot, если он доступен.\n\nПосле пополнения вернитесь сюда и нажмите «Оплатить».";
            case CZ -> "⭐ Jak doplnit Telegram Stars?\n\nHvězdy koupíte v Telegramu přes App Store nebo Google Play. Použít můžete také @PremiumBot, pokud je dostupný.\n\nPoté se sem vraťte a klepněte na „Zaplatit“.";
            case EN -> "⭐ How do I get Telegram Stars?\n\nBuy Stars in Telegram through the App Store or Google Play, or use @PremiumBot if available.\n\nThen come back here and tap Pay.";
        };
    }

    public String invoiceFailed(Language lang) {
        return switch (lang) {
            case RU -> "Не удалось подтвердить отправку счёта. Если счёт не появился, нажмите «Оплатить» ещё раз.";
            case UA -> "Не вдалося підтвердити надсилання рахунку. Якщо рахунок не з’явився, натисніть «Сплатити» ще раз.";
            case CZ -> "Odeslání faktury se nepodařilo potvrdit. Pokud se faktura nezobrazila, klepněte znovu na „Zaplatit“.";
            case EN -> "Couldn’t confirm the invoice was sent. If it hasn’t appeared, tap Pay again.";
        } + "\n/paysupport";
    }

    public String paymentSupport(Language lang) {
        return switch (lang) {
            case RU -> "По вопросам оплаты и возврата напишите @evzen_cz. Укажите дату и номер операции из квитанции Telegram. Не отправляйте пароли или данные карты.";
            case UA -> "Щодо оплати й повернення коштів пишіть @evzen_cz. Укажіть дату й номер операції з квитанції Telegram. Не надсилайте паролі чи дані картки.";
            case CZ -> "Platby a vrácení peněz řeší @evzen_cz. Uveďte datum a číslo transakce z potvrzení Telegramu. Neposílejte hesla ani údaje o kartě.";
            case EN -> "For payment or refund requests contact @evzen_cz with the date and transaction ID from your Telegram receipt. Never send passwords or card details.";
        };
    }

    public String terms(Language lang) {
        String note = switch (lang) {
            case RU -> "Количество совпадений зависит от доступных объявлений. Наличие квартиры не гарантируется. Если Premium уже активен, срок продлевается с даты окончания.";
            case UA -> "Кількість збігів залежить від доступних оголошень. Наявність квартири не гарантована. Чинний Premium продовжується від дати завершення.";
            case CZ -> "Počet shod závisí na dostupných nabídkách. Nalezení bytu není zaručeno. Aktivní Premium se prodlouží od data vypršení.";
            case EN -> "Matches depend on available listings. Finding a home is not guaranteed. Active plans extend from their expiry date.";
        };
        return "Zhytlo CZ · " + STARS + " Telegram Stars\n" + invoiceDescription(lang) + "\n" + note + "\n\n" + paymentSupport(lang);
    }

    public String secondSearchHint(Language lang) {
        return switch (lang) {
            case RU -> "💎 Нужен второй город или другой бюджет? С Premium можно настроить второй независимый поиск и сохранить текущий.";
            case CZ -> "💎 Chcete hledat i v jiném městě nebo s jiným rozpočtem? S Premium si nastavíte druhé nezávislé hledání a zachováte současné.";
            case EN -> "💎 Another city or a different budget? Premium lets you add a second independent search while keeping your current one.";
            default -> "💎 Потрібне друге місто або інший бюджет? З Premium можна налаштувати другий незалежний пошук і зберегти поточний.";
        };
    }

    public String contextualOfferAfterFavorites(Language lang) {
        return switch (lang) {
            case RU -> "⭐ У вас уже несколько сохранённых вариантов. Хотите искать сразу по двум настройкам — например, в другом районе или с другим бюджетом?\n\n💎 Premium даёт второй независимый поиск, приоритетную обработку и до 10 новых уведомлений за цикл.";
            case CZ -> "⭐ Už máte několik uložených nabídek. Chcete hledat podle dvou nastavení najednou — například v jiné lokalitě nebo s jiným rozpočtem?\n\n💎 Premium nabízí druhé nezávislé hledání, prioritní zpracování a až 10 nových upozornění za cyklus.";
            case EN -> "⭐ You already have several saved listings. Want to search with two settings at once—for another area or budget?\n\n💎 Premium includes a second independent search, priority processing, and up to 10 new alerts per cycle.";
            default -> "⭐ У вас уже є кілька збережених варіантів. Хочете шукати одразу за двома налаштуваннями — наприклад, в іншому районі або з іншим бюджетом?\n\n💎 Premium дає другий незалежний пошук, пріоритетну обробку та до 10 нових сповіщень за цикл.";
        };
    }

    public String contextualOfferAfterFreeLimit(Language lang) {
        return switch (lang) {
            case RU -> "⭐ В этом цикле нашлось больше подходящих вариантов. В бесплатной версии отправляется до 5 новых объявлений за цикл.\n\n💎 Premium даёт до 10 уведомлений, приоритетную обработку и варианты с признаками владельца в первую очередь.";
            case CZ -> "⭐ V tomto cyklu se našlo více vhodných nabídek. Ve verzi zdarma posílám až 5 nových inzerátů za jeden cyklus.\n\n💎 Premium nabízí až 10 upozornění, prioritní zpracování a nabídky se znaky přímého majitele jako první.";
            case EN -> "⭐ This cycle found more suitable listings. The free version sends up to 5 new listings per cycle.\n\n💎 Premium includes up to 10 alerts, priority processing, and listings with owner signals first.";
            default -> "⭐ У цьому циклі знайшлося більше відповідних варіантів. У безкоштовній версії надсилається до 5 нових оголошень за цикл.\n\n💎 Premium дає до 10 сповіщень, пріоритетну обробку та варіанти з ознаками власника насамперед.";
        };
    }

    public String rejected(Language lang) { return switch (lang) {
        case RU -> "Не удалось подтвердить оплату Premium. Проверьте перевод или напишите в поддержку — поможем разобраться.";
        case CZ -> "Platbu Premium se nepodařilo potvrdit. Zkontrolujte prosím převod nebo napište podpoře — pomůžeme to vyřešit.";
        case EN -> "We could not confirm your Premium payment. Please check the transfer or contact support and we will help.";
        default -> "Не вдалося підтвердити оплату Premium. Перевірте переказ або напишіть у підтримку — допоможемо розібратися.";
    }; }
    public String activated(Language lang) { return switch (lang) {
        case RU -> "🎉 Premium-доступ активен на 30 дней. У вас до 10 новых уведомлений за цикл, приоритетная обработка и проверенные варианты от владельцев первыми. Настройте второй независимый поиск ниже.";
        case CZ -> "🎉 Premium přístup je aktivní na 30 dní. Máte až 10 nových upozornění za cyklus, prioritní zpracování a ověřené nabídky přímo od majitelů jako první. Níže si nastavte druhé samostatné hledání.";
        case EN -> "🎉 Premium access is active for 30 days. You have up to 10 new alerts per cycle, priority processing, and verified owner listings first. Set up your second independent search below.";
        default -> "🎉 Premium-доступ активний на 30 днів. У вас до 10 нових сповіщень за цикл, пріоритетна обробка та перевірені варіанти від власників першими. Нижче налаштуйте другий незалежний пошук.";
    }; }
    public String chooseRegion(Language lang) { return switch (lang) { case RU -> "💎 Второй поиск: выберите город."; case CZ -> "💎 Druhé hledání: vyberte město."; case EN -> "💎 Second search: choose a city."; default -> "💎 Другий пошук: оберіть місто."; }; }
    public String chooseLayout(Language lang) { return switch (lang) { case RU -> "💎 Второй поиск: выберите тип жилья."; case CZ -> "💎 Druhé hledání: vyberte typ bydlení."; case EN -> "💎 Second search: choose a property type."; default -> "💎 Другий пошук: оберіть тип житла."; }; }
    public String chooseDistrict(Language lang) { return switch (lang) { case RU -> "💎 Второй поиск: выберите район."; case CZ -> "💎 Druhé hledání: vyberte oblast."; case EN -> "💎 Second search: choose a district."; default -> "💎 Другий пошук: оберіть район."; }; }
    public String choosePrice(Language lang) { return switch (lang) { case RU -> "💎 Второй поиск: выберите максимальную цену."; case CZ -> "💎 Druhé hledání: vyberte maximální cenu."; case EN -> "💎 Second search: choose the maximum price."; default -> "💎 Другий пошук: оберіть максимальну ціну."; }; }
    public String searchReady(Language lang, PremiumSearch search) {
        String price = search.getMaxPrice() != null && search.getMaxPrice() > 0 ? search.getMaxPrice() + " Kč" : "—";
        String district = search.getRegionGroup() == null ? "" : "\n📍 " + search.getRegionGroup().getTitle();
        return "✅ " + switch (lang) { case RU -> "Второй поиск активен"; case CZ -> "Druhé hledání je aktivní"; case EN -> "Second search is active"; default -> "Другий пошук активний"; } + ":\n🏙 " + search.getRegion().getTitle() + district + "\n🏠 " + search.getLayout() + "\n💰 " + price;
    }
    public String searchNotConfigured(Language lang) { return switch (lang) {
        case RU -> "Второй Premium-поиск ещё не настроен."; case CZ -> "Druhé Premium hledání ještě není nastaveno.";
        case EN -> "Your second Premium search is not set up yet."; default -> "Другий Premium-пошук ще не налаштований.";
    }; }
    public String paymentMethodTitle(String method) { return switch (method) { case "CESKA_SPORITELNA" -> "Česká spořitelna"; case "RAIFFEISEN" -> "Raiffeisenbank"; case "PRIVATBANK" -> "PrivatBank"; case "PAYPAL" -> "PayPal"; case "REVOLUT" -> "Revolut"; default -> method; }; }
    private String formatInstant(Instant value) { return value == null ? "—" : DATE_FORMAT.format(value); }
}
