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

    public String paymentIntro(Language lang) {
        return switch (lang) {
            case RU -> "⭐ PREMIUM — 99 Kč / месяц\n\n💎 Экономьте своё время и деньги\n\n✅ Два поиска одновременно — по разным городам, ценам или условиям.\n⚡ Приоритетная обработка — новые подходящие объявления приходят раньше.\n🏠 Больше вариантов — до 10 новых объявлений за один цикл поиска.\n🔑 Меньше посредников — объявления с доступными признаками собственника отправляются первыми.\n\nВыберите удобный способ оплаты. Доступ активируется на 30 дней после проверки оплаты.";
            case CZ -> "⭐ PREMIUM — 99 Kč / měsíc\n\n💎 Šetřete čas i peníze\n\n✅ Dvě hledání současně — pro různá města, rozpočty nebo podmínky.\n⚡ Prioritní zpracování — nové vhodné nabídky dostanete dříve.\n🏠 Více možností — až 10 nových nabídek během jednoho cyklu hledání.\n🔑 Méně zprostředkovatelů — nabídky s dostupnými znaky přímého majitele posílám jako první.\n\nVyberte si způsob platby. Přístup aktivuji na 30 dní po ověření platby.";
            case EN -> "⭐ PREMIUM — 99 Kč / month\n\n💎 Save time and money\n\n✅ Two searches at once — for different cities, budgets, or requirements.\n⚡ Priority processing — receive matching new listings earlier.\n🏠 More opportunities — up to 10 new listings in one search cycle.\n🔑 Fewer agents — listings with available owner signals are sent first.\n\nChoose a payment method. Access is activated for 30 days after payment is verified.";
            default -> "⭐ PREMIUM — 99 Kč / місяць\n\n💎 Заощаджуйте свій час і гроші\n\n✅ Два пошуки одночасно — за різними містами, цінами або умовами.\n⚡ Пріоритетна обробка — нові відповідні оголошення надходитимуть раніше.\n🏠 Більше варіантів — до 10 нових оголошень за один цикл пошуку.\n🔑 Менше посередників — оголошення з доступними ознаками власника надсилатимуться першими.\n\nОберіть зручний спосіб оплати. Доступ активується на 30 днів після перевірки оплати.";
        };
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

    public String paymentInstructions(Language lang, String method) {
        String details = "CESKA_SPORITELNA".equals(method) ? switch (lang) {
            case RU -> "Переведите 99 Kč на счёт Česká spořitelna:";
            case CZ -> "Pošlete 99 Kč na účet České spořitelny:";
            case EN -> "Transfer 99 Kč to the Česká spořitelna account:";
            default -> "Перекажіть 99 Kč на рахунок Česká spořitelna:";
        } + "\n6096691033/0800\nYevhen Shkuropat\nIBAN: CZ94 0800 0000 0060 9669 1033\nBIC/SWIFT: GIBACZPX"
                : "RAIFFEISEN".equals(method) ? switch (lang) {
            case RU -> "Откройте банковское приложение и переведите 99 Kč на счёт:\n972026002/5500";
            case CZ -> "Otevřete bankovní aplikaci a pošlete 99 Kč na účet:\n972026002/5500";
            case EN -> "Open your banking app and transfer 99 Kč to:\n972026002/5500";
            default -> "Відкрийте банківський застосунок і переказуйте 99 Kč на рахунок:\n972026002/5500";
        } : switch (lang) {
            case RU -> "Нажмите «Оплатить» ниже и укажите сумму 99 Kč.";
            case CZ -> "Klikněte níže na „Zaplatit“ a zadejte částku 99 Kč.";
            case EN -> "Tap “Pay” below and enter 99 Kč.";
            default -> "Натисніть «Оплатити» нижче та вкажіть суму 99 Kč.";
        };
        return switch (lang) {
            case RU -> "💎 Premium на 30 дней — 99 Kč\n\n1️⃣ " + details + "\n\n2️⃣ Сразу после оплаты нажмите кнопку «Я оплатил».\n\nЯ проверю перевод и активирую Premium на 30 дней.";
            case CZ -> "💎 Premium na 30 dní — 99 Kč\n\n1️⃣ " + details + "\n\n2️⃣ Hned po zaplacení klikněte na tlačítko „Zaplatil/a jsem“.\n\nPlatbu zkontroluji a aktivuji Premium na 30 dní.";
            case EN -> "💎 Premium for 30 days — 99 Kč\n\n1️⃣ " + details + "\n\n2️⃣ Right after paying, press “I paid”.\n\nI will verify the payment and activate Premium for 30 days.";
            default -> "💎 Premium на 30 днів — 99 Kč\n\n1️⃣ " + details + "\n\n2️⃣ Одразу після оплати натисніть кнопку «Я сплатив/ла».\n\nЯ перевірю переказ і активую Premium на 30 днів.";
        };
    }

    public String submitted(Language lang) { return switch (lang) {
        case RU -> "✅ Готово, заявка у меня. Я проверю оплату и активирую Premium на 30 дней.";
        case CZ -> "✅ Hotovo, žádost už mám. Platbu zkontroluji a aktivuji Premium na 30 dní.";
        case EN -> "✅ Done, I have your request. I will verify the payment and activate Premium for 30 days.";
        default -> "✅ Готово, заявка вже в мене. Я перевірю оплату й активую Premium на 30 днів.";
    }; }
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
    public boolean isPaymentMethod(String method) { return "CESKA_SPORITELNA".equals(method) || "RAIFFEISEN".equals(method) || "PRIVATBANK".equals(method) || "PAYPAL".equals(method) || "REVOLUT".equals(method); }
    public String paymentMethodTitle(String method) { return switch (method) { case "CESKA_SPORITELNA" -> "Česká spořitelna"; case "RAIFFEISEN" -> "Raiffeisenbank"; case "PRIVATBANK" -> "PrivatBank"; case "PAYPAL" -> "PayPal"; case "REVOLUT" -> "Revolut"; default -> method; }; }
    public String paymentUrl(String method) { return switch (method) { case "PRIVATBANK" -> "https://www.privat24.ua/send/47m35"; case "PAYPAL" -> "https://www.paypal.me/YEVHENSHKUROPAT"; case "REVOLUT" -> "https://revolut.me/evzen13"; default -> null; }; }
    private String formatInstant(Instant value) { return value == null ? "—" : DATE_FORMAT.format(value); }
}
