# Ссылки настроек re:gram

Для настроек, которые раньше копировались через `nasettings`, используется адрес
`https://t.me/regramoff/settings?screen=<экран>&r=<строка>`. `screen` нужен, потому
что одна и та же строка может встречаться на разных экранах. Например:

- [Папки-чипсы во встроенном оформлении](https://t.me/regramoff/settings?screen=regram_native_visual&r=chipFolders)
- [Включение папок-чипсов](https://t.me/regramoff/settings?screen=regram_chip_folders&r=native_style_chips)
- [Шрифт приложения](https://t.me/regramoff/settings?screen=regram_fonts&r=regramApplicationFont)
- [Обход блокировок](https://t.me/regramoff/settings?screen=regram_tgws&r=tgWsEnabled)
- [Системные эмодзи](https://t.me/regramoff/settings?screen=emoji&r=useSystemEmoji)
- [Переводчик](https://t.me/regramoff/settings?screen=translator&r=translationProvider)

Зажмите доступную для копирования строку и выберите «Копировать ссылку».
Ссылки на настройки прокрутят экран до строки, но не нажмут её. Для поддерживаемых
параметров переводчика импорт значения `v` требует отдельного подтверждения.
Для скрытого экрана код-пароля по-прежнему требуется локальный ключ устройства.

## Совместимость

- Уже существующие адреса re:gram не меняются: [главный экран](https://t.me/regramoff/settings),
  [плагины](https://t.me/regramoff/settings?r=plugins), [функционал re:gram](https://t.me/regramoff/features),
  [анимация переходов](https://t.me/regramoff/navigation?r=transitionAnimation) и
  [меню вкладки «Плагины»](https://t.me/regramoff/navigation?r=pluginsTabMenu).
- Прежние `nasettings/<экран>`, `tg:neko`, `exteraless/<категория>` и параметры
  `row`/`value` принимаются для совместимости. При обработке старой ссылки
  `nasettings/regram_native_visual?r=chipFolders` открывается тот же экран, что и у новой.
- `https://t.me/exteraSettings?s=transitionAnimation` открывает настройку переходов.
  При наличии `p` этот адрес остаётся ссылкой на плагин.
- `t.me/regramoff` без категории, адреса с похожими именами и неизвестные пути
  не считаются ссылками настроек. Список экранов закрытый, имя класса не берётся из URL.

`SettingsHelper.settingsLink()` формирует ссылку с кодированием параметров через
`Uri.Builder`, `linkPathFor()` выбирает путь, `processDeepLink()` обрабатывает
входящие ссылки. Внутренние ключи настроек не меняются. Тесты:
`tests/test_settings_link_branding.py`, `tests/test_native_settings_links.py`,
`tests/test_transition_animation.py`, `tests/test_regram_features_hub.py`.
