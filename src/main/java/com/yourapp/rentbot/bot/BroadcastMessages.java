package com.yourapp.rentbot.bot;

import com.yourapp.rentbot.i18n.Language;

final class BroadcastMessages {
    private BroadcastMessages() {}

    static String milestone1500Text(Language lang) {
        return switch (lang) {
            case RU -> """
                    🎉 Нас уже 1500 в Zhytlo CZ!

                    Спасибо, что пользуетесь ботом для поиска жилья в Чехии.

                    Если бот помогает вам, поделитесь им с друзьями — возможно, кому-то это тоже сэкономит время.

                    А если хотите поддержать развитие проекта, можно сделать это кнопкой ниже 💙
                    """;
            case CZ -> """
                    🎉 V Zhytlo CZ je nás už 1500!

                    Děkuji, že používáte bot pro hledání bydlení v Česku.

                    Pokud vám bot pomáhá, sdílejte ho s přáteli — možná někomu také ušetří čas.

                    Pokud chcete podpořit rozvoj projektu, můžete to udělat tlačítkem níže 💙
                    """;
            case EN -> """
                    🎉 There are already 1500 of us in Zhytlo CZ!

                    Thank you for using the bot to search for housing in Czechia.

                    If the bot helps you, share it with friends — it may save someone time too.

                    If you want to support the project, you can do it with the button below 💙
                    """;
            default -> """
                    🎉 Нас уже 1500 у Zhytlo CZ!

                    Дякую, що користуєтесь ботом для пошуку житла в Чехії.

                    Якщо бот допомагає вам, поділіться ним з друзями — можливо, комусь це теж зекономить час.

                    А якщо хочете підтримати розвиток проєкту, можете зробити це кнопкою нижче 💙
                    """;
        };
    }

    static String reactivationText(String filterSummary, Language lang) {
        return switch (lang) {
            case RU -> "Привет 👋\n\n"
                    + "Ваш поиск аренды все еще включен. Если вариантов стало мало или фильтр уже неактуален, можно быстро изменить город, район, тип жилья или бюджет.\n\n"
                    + filterSummary;
            case CZ -> "Ahoj 👋\n\n"
                    + "Vaše hledání nájmu je stále zapnuté. Pokud je nabídek málo nebo filtr už není aktuální, můžete rychle upravit město, oblast, typ bydlení nebo rozpočet.\n\n"
                    + filterSummary;
            case EN -> "Hi 👋\n\n"
                    + "Your rent search is still active. If there are not enough listings or your filter is outdated, you can quickly update the city, district, housing type, or budget.\n\n"
                    + filterSummary;
            default -> "Привіт 👋\n\n"
                    + "Ваш пошук оренди все ще увімкнений. Якщо варіантів стало мало або фільтр вже неактуальний, можна швидко змінити місто, район, тип житла або бюджет.\n\n"
                    + filterSummary;
        };
    }

    static String inactiveReactivationText(String filterSummary, Language lang) {
        return switch (lang) {
            case RU -> "Привет 👋\n\nМы сохранили ваш поиск. Нажмите кнопку ниже — и снова будем присылать подходящие объявления. Ничего настраивать заново не нужно.\n\n" + filterSummary;
            case CZ -> "Ahoj 👋\n\nVaše hledání jsme uložili. Klepněte na tlačítko níže a znovu vám budeme posílat vhodné nabídky. Nemusíte nic nastavovat znovu.\n\n" + filterSummary;
            case EN -> "Hi 👋\n\nWe saved your search. Tap the button below and we will start sending matching listings again. You do not need to set anything up again.\n\n" + filterSummary;
            default -> "Привіт 👋\n\nМи зберегли ваш пошук. Натисніть кнопку нижче — і знову надсилатимемо відповідні оголошення. Нічого налаштовувати заново не потрібно.\n\n" + filterSummary;
        };
    }

    static String searchStatusText(String filterSummary, boolean premiumUser, int quietDays, Language lang) {
        String premiumNote = premiumUser ? switch (lang) {
            case RU -> "\n\n🏡 Проверенные варианты от владельцев отправлю первыми, как только они появятся.";
            case CZ -> "\n\n🏡 Ověřené nabídky přímo od majitelů pošlu jako první, jakmile se objeví.";
            case EN -> "\n\n🏡 I will send verified owner listings first as soon as they appear.";
            default -> "\n\n🏡 Перевірені варіанти від власників надішлю першими, щойно вони з’являться.";
        } : "";

        return switch (lang) {
            case RU -> "🔎 Я продолжаю искать варианты по вашему фильтру.\n\nЗа последние " + quietDays
                    + (quietDays == 4 ? " дня" : " дней") + " я не отправлял вам новых объявлений. Проверяю Sreality, Bezrealitky, Bazoš и объявления от владельцев. Как только найдётся подходящий вариант — сразу пришлю его."
                    + premiumNote + "\n\n" + filterSummary;
            case CZ -> "🔎 Stále hledám nabídky podle vašeho filtru.\n\nZa posledních " + quietDays
                    + " dní jsem vám neposlal žádné nové nabídky. Kontroluji Sreality, Bezrealitky, Bazoš a nabídky od majitelů. Jakmile najdu vhodnou nabídku, ihned ji pošlu."
                    + premiumNote + "\n\n" + filterSummary;
            case EN -> "🔎 I am still searching for listings that match your filter.\n\nI haven’t sent you any new listings in the last " + quietDays
                    + " days. I am checking Sreality, Bezrealitky, Bazoš, and owner listings. As soon as a suitable listing appears, I will send it right away."
                    + premiumNote + "\n\n" + filterSummary;
            default -> "🔎 Я продовжую шукати варіанти за вашим фільтром.\n\nЗа останні " + quietDays
                    + (quietDays == 4 ? " дні" : " днів") + " я не надсилав вам нових оголошень. Перевіряю Sreality, Bezrealitky, Bazoš та оголошення від власників. Щойно знайду відповідний варіант — одразу надішлю."
                    + premiumNote + "\n\n" + filterSummary;
        };
    }

    static String reactivationActivatedText(Language lang) {
        return switch (lang) {
            case RU -> "✅ Поиск снова включён. Новые подходящие объявления будут приходить автоматически.";
            case CZ -> "✅ Hledání je znovu zapnuté. Nové vhodné nabídky vám budou chodit automaticky.";
            case EN -> "✅ Your search is active again. New matching listings will arrive automatically.";
            default -> "✅ Пошук знову увімкнено. Нові відповідні оголошення приходитимуть автоматично.";
        };
    }
}
