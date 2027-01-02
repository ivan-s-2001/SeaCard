# Картёнок на Android

- Коснитесь карты в кошельке или виджете. Появятся код и номер. Свайп вниз вернёт к списку.
- Удерживайте карту и выберите «В избранное». Виджет «Картёнок · Избранное» вмещает четыре карты. При заполнении приложение предложит замену. Все карты доступны и в отдельном виджете.
- Кнопка «Ярлык» добавляет выбранную карту на рабочий стол после подтверждения Android.
- В быстрых настройках Android можно включить плитку «Картёнок». Она открывает кошелёк после разблокировки.
- Используйте постоянные коды. Каталог обложек не выдаёт новые карты.
- Тестовый ключ подписи может меняться. До переустановки экспортируйте карты в настройках. Чеки в экспорт не входят.

## Часы — отдельные адаптеры после телефона

- Wear OS: отдельное приложение на часах с локальной копией разрешённых постоянных карт; передача через официальный Wearable Data Layer. Подходит в том числе для Xiaomi Watch 2/2 Pro и Samsung Galaxy Watch с Wear OS.
- Huawei: полноценные HarmonyOS Watch и Lite Wearable (GT/Fit) имеют разные SDK и ограничения. Для интеграции предусмотрен Huawei Wear Engine; релиз зависит от модели, региона и верификации разработчика.
- Xiaomi Watch S5 46 мм: официальный FAQ прямо указывает отсутствие установки сторонних приложений. Нет подтверждённого штатного API для произвольных бонусных QR. Поддержка подключения Gadgetbridge сама по себе не означает поддержку карт.
- Amazfit/Zepp OS и Bangle.js: есть известный путь через Catima + Gadgetbridge для поддерживаемых моделей. Garmin — отдельный Connect IQ, с поддержкой карточных приложений в Gadgetbridge последних версий. Apple Watch — отдельная iOS/watchOS-разработка.
- Нельзя обещать приложение для любых часов: прошивки, дисплей и правила установки различаются. Для устройств без сторонних приложений проверяем штатный кошелёк, не вмешиваемся в прошивку.

Официальные источники:
https://developer.android.com/training/wearables/data/overview
https://developer.huawei.com/consumer/en/hms/huawei-wearengine
https://developer.huawei.com/consumer/en/doc/lite-wearable-guides/lite-wearable-bpta-guide/
https://www.mi.com/global/support/faq/details/KA-703529/
https://gadgetbridge.org/basics/integrations/cards/
https://gadgetbridge.org/blog/release-2026_11_00/
https://docs.zepp.com/docs/guides/tools/zepp-app/
https://developer.apple.com/documentation/watchconnectivity/transferring-data-with-watch-connectivity
