# re:gram 13.4.3 — release APK и архив исходников

- APK: [`regram-v13.4.3(13040300)-release-arm64-v8a.apk`](<../artifacts/regram-v13.4.3(13040300)-release-arm64-v8a.apk>).
- Размер APK: **94 665 206 байт (90,28 MiB)**.
- Package **app.regram.android**, `versionName=13.4.3`, `versionCode=13040300`.
- **arm64-v8a**; minSdk 24, targetSdk 36, compileSdk 37; без debuggable.
- Основа exteraless **13.4.3 / 7403 / layer 236**, commit
  `b6659fcb8ca165b7bd1d90f51cdd54429948ab5d`, [Actions 47694994594](https://github.com/exteraless/exteraless/actions/runs/47694994594).
- Подпись совпадает с APK **13.3.1**, versionCode увеличен с `13030100`.
- Старые APK не перезаписывались. Git commit, публикация и установка на устройство не выполнялись.

## Что включено

- [Новая основа 13.4.3](BASE_47694994594.md) с сохранёнными локальными интеграциями.
- [Bandcamp в нативном поиске музыки](MUSIC_ONLINE.md), рядом с Telegram,
  SoundCloud и YouTube Music: поиск через downloader Bandcamp extractor yt-dlp,
  получение отдельного аудиофайла, общий плеер, очередь, лайки и офлайн-библиотека.
- По запросу пользователя [удалены](REMOVED_FEATURES.md) «Обход блокировки»
  (включая Java/JNI/native-транспорт), встроенный Player Color и предложение/
  установщик пакета из `@regram_backdoor_plugins`.
- Штатные прокси, обычная палитра плеера, ручная установка плагинов и остальные
  независимые функции сохранены. WebSocket-библиотека кошелька не удалялась.

## Сборка

Использованы существующие локальные Telegram credentials, Firebase-конфигурация
и release-keystore, **без `REGRAM_COMPILE_CHECK`, API-заглушек и пропуска native-сборки**.
Сборка выполнялась вне исходного дерева:

```sh
REGRAM_BUILD_DIR=/home/atb/projects/regram-feature-removal \
NATIVE_TARGET=arm64-v8a CHAQUOPY_BUILD_PYTHON=/usr/local/bin/python3.11 \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

**BUILD SUCCESSFUL in 12m 1s**, 354 tasks: 210 executed, 120 from cache,
24 up-to-date. Выполнены полная native-линковка, сборка Chaquopy runtime,
Java/Kotlin/AIDL, R8, shrinking ресурсов, упаковка и release signing.
Использованы JDK 21, Gradle 9.9.2, app NDK 27.2.12479018, Media3 NDK 28.2.13676358,
Python 3.11 и CMake из установленных build tools.
Crashlytics mapping на сервер не загружался; локальная копия:
`reports/release-13.4.3/mapping.txt.gz`.

В журнале остаются upstream C/C++/deprecated API warnings и R8 warning о
`META-INF/services/javax.script.ScriptEngineFactory`. Они не остановили сборку
и не доказывают работоспособность соответствующих интеграций на Android.

## Проверки APK

- `tools/verify_release_apk.py --abi arm64-v8a`: **успешно** — package,
  ABI, подпись, Python engine, post-R8 FFmpeg JNI и TgNet registration snapshot.
- `aapt dump badging`: версия/code/package/SDK/ABI корректны, debuggable отсутствует.
- `apksigner verify --verbose --print-certs`: валидная APK Signature Scheme v2,
  сертификат совпадает с 13.3.1.
- `zipalign -c -P 16 4`: **успешно**. Все **19** библиотек `lib/arm64-v8a/*.so`
  — ELF64/AArch64, LOAD alignment **не меньше 16 KiB**.
- Проверены CRC APK и вложенных Chaquopy IMY/ZIP. В упакованном Python-коде есть
  `_bc_search`, `_bc_track_url`, `_BandcampSearchParser`; включён Bandcamp extractor
  pinned `yt-dlp==2026.11.23`. В post-R8 DEX присутствует название Bandcamp.
- В DEX, mapping и ресурсах проверено отсутствие удалённых функций и их ключей.
- Widget sandbox bundle и профиль настроек в APK побайтно совпадают с исходниками.
- Хеши критичных Java/Python/resources/version inputs совпадают с build tree.
  Native inputs совпадают после исключения одного `local.properties` из
  **неиспользуемого WebRTC AAR-примера**, который `rsync` не копирует и ZIP не включает.
  Это developer-конфигурация примера, не изменение компилируемого native-кода.
- Полный host-suite перед release: **764 passed, 39 skipped, 27 subtests passed**.
  Повтор полного suite после упаковки не заявляется: использован лог
  `reports/bandcamp/host-tests.log`, скопированный в `reports/release-13.4.3/tests.log`.
  Исполняемые исходники после этого не менялись.
- После упаковки повторены version/provenance, удаления, Bandcamp и native-cache
  регрессии: **41 passed** за 5.94 s; `final-regressions.log`, exit **0**.

APK SHA-256:

```text
43ccacaa7a506689873c624a07fe2f3214d4c200cec430cd19ecd9d38d78039f
```

Сертификат SHA-256:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

Метаданные и журналы: `reports/release-13.4.3/`, включая `build.log`,
`build.exit=0`, `verify.log`, `verify.exit=0`, `package-checks.log`,
`package-checks.exit=0`, `artifact.json`, `signature.log`, `badging.log`.

## Архив исходников

[`artifacts/regram-v13.4.3-source.zip`](../artifacts/regram-v13.4.3-source.zip)
содержит **текущее рабочее дерево**, а не старый Git HEAD: код приложения,
модули, развёрнутые доступные исходники зависимостей, необходимые upstream
prebuilt-архивы, ресурсы, тесты, документацию и build helpers.
Корневая папка ZIP — `regram-13.4.3-source/`.

Не включаются `.git`, локальные `local.properties`, Firebase-конфигурация,
keystore/пароли, старые APK, build outputs/кэши, логи, отчёты и crash dumps.
Исходные каталоги зависимостей с именем `build` (например libvpx и boost-regex)
сохранены: они не являются Gradle-кэшем.

При упаковке проверяются отсутствие настроенных локальных секретов,
CRC всех записей и SHA-256 каждого исходного файла. Дополнительный
`SOURCE_ARCHIVE_MANIFEST.json` в корне ZIP фиксирует список файлов, размеры,
SHA-256 и символьные ссылки. Хеш самого ZIP записывается в соседний
`regram-v13.4.3-source.zip.sha256`, чтобы избежать самоссылки внутри архива.
Результаты упаковки: `source-archive.json` и `source-archive.log` в каталоге отчётов.

Для пересборки нужны SDK/NDK/JDK/Python/Gradle из README и **собственные**
Telegram API credentials, Firebase-конфигурация и ключ подписи. Подмодули
в архиве уже развёрнуты; повторная Git-инициализация перед обычной сборкой
не нужна. Необходимые секреты намеренно не являются частью ZIP.

## Ограничения

**На Android-устройстве APK не запускался.** Это подписанный release-кандидат,
не опубликованный и не прошедший device validation релиз. Нужны проверки
установки поверх 13.3.1, миграций/входа/push, музыки и загрузки в профиль,
виджетов, плагинов/разрешений, звонков/HD Bluetooth, speech, камеры и навигации.

Live-проверка Bandcamp из текущего окружения вернула **Client Challenge**;
yt-dlp корректно сообщил `blocked`. Успешные поиск/скачивание Bandcamp и
воспроизведение на устройстве **не подтверждены**. Упаковка extractor и тесты
не гарантируют доступность внешних сервисов в конкретной сети или регионе.
