# Проверка интерфейса «Картёнка»

Сценарии запускаются на Android 15. Снимки с тестовыми данными сохраняются в артефакте `android-ui-proof`.

| Раздел | Снимки |
|---|---|
| Кошелёк | wallet-empty, wallet, deck, favorites, search-empty |
| Сохранённые карты | local-retail, local-checkout, checkout |
| Добавление | add-card, catalogue, catalogue-search, scanner, scan-options, manual-code, manual-valid, card-editor |
| Управление | settings, about, appearance, manage, folder, watch |
| Покупки | purchases-empty, purchases-list, purchases-search-empty, purchase-detail |

Для каждой карты проверяется собственный локальный код. Проверка манифеста подтверждает отсутствие сетевого разрешения и экранов кабинетов. Разрешение камеры требуется только для съёмки и сканирования. Физические часы и кассовый сканер требуют отдельной проверки.
