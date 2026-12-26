<p align="center">
  <img src="assets/logo.png" width="112" height="112" alt="Иконка re:gram">
</p>

<h1 align="center">re:gram</h1>

<p align="center">
  Неофициальный клиент Telegram для Android с настройками чатов, музыкой и плагинами.
</p>

<p align="center">
  <a href="docs/BASE_13ffa83.md"><img src="https://img.shields.io/badge/Исходники-13.4.6-39748F?style=flat&amp;labelColor=263F4B&amp;logo=github&amp;logoColor=white" alt="Версия исходников: 13.4.6"></a>
  <a href="#установка"><img src="https://img.shields.io/badge/Android-7.0%2B-26766D?style=flat&amp;labelColor=263F4B&amp;logo=android&amp;logoColor=white" alt="Android 7.0 и новее"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/Лицензия-GPLv3-39748F?style=flat&amp;labelColor=263F4B" alt="Лицензия GPLv3"></a>
</p>

<p align="center">
  <a href="https://github.com/djsigggma-commits/Regram/releases"><strong>Скачать APK</strong></a> ·
  <a href="https://t.me/regramoff">Канал в Telegram</a> ·
  <a href="#подготовка-сборки">Собрать из исходников</a>
</p>

## Установка

В [GitHub Releases](https://github.com/djsigggma-commits/Regram/releases) выберите APK для своего устройства. Большинству современных телефонов подходит `arm64-v8a`. Перед установкой сверьте SHA-256 файла с контрольной суммой в описании выпуска.

re:gram (`app.regram.android`) можно установить рядом с Telegram. Для обновления нужен APK с той же подписью и бо́льшим `versionCode`. Ваши настройки сохранятся.

> Сборка 13.4.6 с [новым стартовым профилем](docs/DEFAULT_SETTINGS.md) пока не опубликована. Её ещё нужно [проверить на устройстве](docs/INTEGRATION.md#проверка-на-устройстве-после-успешной-сборки).

## Возможности

Откройте **Настройки re:gram → ★**. Здесь можно поменять порядок вкладок, выбрать профиль оформления или поставить таймер сна. Чтобы добавить настройку в избранное, удерживайте её строку в результатах поиска.

| Раздел | Что можно сделать |
| :--- | :--- |
| [Оформление](docs/NATIVE_VISUAL_SETTINGS.md) | Выберите общий цвет для имён и аватаров, добавьте аватары к упоминаниям или расположите все сообщения слева. |
| [Чаты](docs/FEATURE_ROLLOUT.md#этап-6-шаблоны-ответов-и-оформление-отдельного-чата) | В меню **⋮ → Инструменты чата** измените форму и прозрачность пузырей для одного диалога. Там же можно посмотреть шаблон ответа и вставить его в черновик без отправки. |
| [Музыка](docs/MUSIC_ONLINE.md) | Ищите треки в Telegram, SoundCloud, YouTube Music и Bandcamp. Сохраняйте треки [для прослушивания офлайн](docs/MUSIC_LIBRARY.md). В плеере есть пятиполосный эквалайзер и [тексты песен](docs/LYRICS_SOURCES.md). |
| [Плагины](docs/FEATURE_ROLLOUT.md#этап-1-настройки-панель-плагины-заметки-и-музыка) | Удерживайте вкладку «Плагины», чтобы открыть настройки нужного плагина. Ярлык можно скрыть, оставив плагин включённым. |
| [Подключение](docs/TGWS_PROXY.md) | В настройках прокси нажмите «Активировать обход». Удерживайте строку, чтобы выбрать маршрут или проверить задержку. Обход действует только на соединения Telegram и по умолчанию выключен. |

В разделе **[Функционал re:gram](docs/REGRAM_FEATURES_HUB.md)** также доступны [HD-звук звонков по Bluetooth](docs/BLUETOOTH_HD_CALLS.md), [просмотр документов](docs/NATIVE_DOC_VIEWER.md), [S Pen](docs/NATIVE_SPEN.md) и [Termux Bridge](docs/NATIVE_TERMUX_BRIDGE.md).

## Подготовка сборки

Для Linux x86_64 нужны JDK 21, Android SDK 37, NDK и CMake из проекта, Gradle 9.9.2, Python 3.11, Go 1.25+ и `rsync`.

1. После клонирования репозитория восстановите подмодули: `./tools/restore_submodules.sh .`.
2. Создайте `local.properties` по [примеру](local.properties.example). Укажите свои Telegram API ID и hash. Добавьте конфигурацию Firebase для `app.regram.android` в `TMessagesProj/google-services.json`.
3. Задайте `JAVA_HOME` и `GRADLE_BIN`. Для `REGRAM_BUILD_DIR` выберите отдельный каталог вне исходников: `tools/build.sh` удаляет из него файлы, которых нет в проекте. В команде ниже замените `/path/to/python3.11` на путь к интерпретатору.

```sh
python3 -m pytest tests -q
python3 tools/check_build_env.py
NATIVE_TARGET=arm64-v8a CHAQUOPY_BUILD_PYTHON=/path/to/python3.11 \
  ./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g :TMessagesProj:assembleDebug
```

Для [подписанного выпуска](docs/RELEASE.md) нужен собственный ключ. Не добавляйте ключи, пароли и локальную конфигурацию в Git. `REGRAM_COMPILE_CHECK=1` подходит только для проверки компиляции.

[История изменений](docs/FEATURE_ROLLOUT.md) · [Ссылки на настройки](docs/SETTINGS_LINKS.md) · [Производительность](docs/PERFORMANCE.md) · [Нумерация версий](docs/VERSIONING.md)

## Авторы и лицензии

Дизайн: [@ihufe](https://t.me/ihufe). Разработка: [@lime_2612](https://t.me/lime_2612) и [@atb_ptzhn](https://t.me/atb_ptzhn).

re:gram основан на [exteraless `ci-13ffa83`](https://github.com/exteraless/exteraless/releases/tag/ci-13ffa83) и [exteraGram](https://github.com/exteraSquad/exteraGram). В клиент вошли отдельные функции Inugram и Nagram XF. MonoColor UI, AllLeft, MentionAvatars и меню вкладки «Плагины» основаны на работах [@limeplug](https://t.me/limeplug).

[GNU GPL v3](LICENSE) · [Дополнительные условия exteraGram](ADDITIONAL_TERMS.md) · [TgWsProxy](https://github.com/Regstar2/tg-ws-proxy-android) от Regstar2 ([GPLv3](TMessagesProj/tgwsproxy/LICENSE))

<details>
<summary>Пакеты иконок и их лицензии</summary>

- [Solar Icon Set](https://github.com/480-Design/Solar-Icon-Set) от 480 Design, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). SVG преобразованы в VectorDrawable. [Дополнительные иконки](Tools/icons_custom) распространяются на тех же условиях.
- [Remix Icon](https://github.com/Remix-Design/RemixIcon) от Remix-Design и [Material Icons / Symbols](https://github.com/google/material-design-icons) от Google, Apache License 2.0.
- [Simple Icons](https://github.com/simple-icons/simple-icons), CC0 1.0.

[Список иконок](Tools/icon_packs_manifest.json) · [Генератор пакетов](Tools/generate_icon_packs.py) · [Генератор дополнительных иконок](Tools/build_custom_icons.py)

</details>
