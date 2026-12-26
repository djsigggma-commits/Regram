# re:gram 13.3.1 — новая основа и музыка профиля

- APK: [`regram-v13.3.1(13030100)-release-arm64-v8a.apk`](<../artifacts/regram-v13.3.1(13030100)-release-arm64-v8a.apk>).
- Размер: **91 423 918 байт (87,19 MiB)**.
- Package **app.regram.android**, `versionName=13.3.1`, `versionCode=13030100`.
- **arm64-v8a**; minSdk 24, targetSdk 36, compileSdk 37; без debuggable.
- Основа exteraless **13.3.1 / 7346 / layer 234**, точный commit
  `996db78c7bba8c6fc4e33d85ede9db21141aa12a`, [Actions 46301415876](https://github.com/exteraless/exteraless/actions/runs/46301415876).
- Подпись совпадает с предыдущим APK 13.2.3.5; код версии увеличен.
- Предыдущие APK не перезаписаны. Публикация и установка на устройство не выполнялись.

## Включённые изменения

- [Новая upstream-основа](BASE_46301415876.md): ASR/LID, диктовка и live captions,
  обновлённый SDK плагинов, изоляция виджетов, папки, исправления Telegram 13.3.1.
  Локальные функции и брендинг re:gram сохранены.
- [Исправлено отсутствие «Добавить в профиль» для внешней музыки](PROFILE_MUSIC_UPLOAD.md):
  **Плеер → ⋮ → Добавить в профиль** доступно для YouTube Music и SoundCloud.
  Аудио сначала загружается в Telegram, затем настоящий серверный документ
  передаётся в `account.saveMusic`. Успех показывается только после `BoolTrue`.
  Для сохранённого трека доступно удаление. Сердечко медиатеки остаётся локальным лайком.
- Сохранение mapping после перезапуска, изоляция account slot/user ID,
  защита от повторных нажатий и поздних callbacks, обработка ошибок,
  file-reference retry, watchdog и очистка временной копии.
- Прежние локальные функции плеера, источники текстов, spring-навигация,
  AllLeft, темы, S Pen, Doc Viewer, Termux Bridge и WebSocket не отключались ради сборки.

## Сборка

Release preflight прошёл. Использованы существующие локальные Telegram credentials,
Firebase-конфигурация и release-keystore, **без `REGRAM_COMPILE_CHECK` и заглушек**.
Сборочная копия: `/home/atb/projects/regram-base-46301415876`.

```sh
REGRAM_BUILD_DIR=/home/atb/projects/regram-base-46301415876 \
NATIVE_TARGET=arm64-v8a CHAQUOPY_BUILD_PYTHON=/usr/local/bin/python3.11 \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

**BUILD SUCCESSFUL in 11m 9s**, 290 tasks: 185 executed, 101 from cache,
4 up-to-date. Полностью собрана и слинкована release native-часть новой основы;
выполнены R8, shrinking ресурсов, упаковка Python runtime и release signing.
Crashlytics mapping на сервер не загружался; локальная копия сохранена
в `reports/release-13.3.1/mapping.txt.gz`.

В журнале есть предупреждения deprecated CMake/Gradle API и R8 о service entry
`javax.script.ScriptEngineFactory`. Они не остановили сборку и не являются
доказательством проверки этих интеграций в работе на Android.

## Проверки готового APK

- `tools/verify_release_apk.py --abi arm64-v8a`: **успешно** — package, ABI,
  Chaquopy, подпись, post-R8 FFmpeg JNI и TgNet registration snapshot.
- `apksigner verify --verbose --print-certs`: подпись валидна, сертификат
  совпадает с APK 13.2.3.5.
- `aapt dump badging`: package/version/code/SDK/ABI, отсутствует debuggable.
- `zipalign -c -P 16 4`: успешно.
- Все **19** native-библиотек в `lib/arm64-v8a/` — ELF64/AArch64,
  LOAD alignment **не меньше 16 KiB**.
- CRC APK и вложенных Python ZIP/IMY проверены. Включены `regram_lyrics`,
  `regram_music_online`, `yt_dlp`; это проверка упаковки, не исполнения на устройстве.
- Widget sandbox bundle в APK побайтно совпадает с текущим источником.
- Критичные player/version/resource inputs совпадают с build tree;
  `ProfileMusicUpload` присутствует в release R8 mapping.
- SHA-256 скопированного APK проверен по sidecar-файлу.
- Host suite до release-сборки: **703 passed, 32 skipped, 27 subtests passed**,
  122.18 s. После этого исполняемые исходники не менялись, обновлялась документация.
  Лог скопирован из `reports/profile-music-upload/host-tests.log`;
  это не отдельный повтор полного suite после упаковки.
- После упаковки повторены provenance/version/menu/upload регрессии:
  **11 passed** за 4.00 s (`final-regression.log`, exit 0).
- Native fingerprint исходников совпадает с release build tree; в текстовых
  release-логах не обнаружены значения настроенного API hash/паролей.

Логи и метаданные: `reports/release-13.3.1/` — `build.log`, `build.exit=0`,
`preflight.log`, `verify.log`, `verify.exit=0`, `package-checks.log`,
`package-checks.exit=0`, `signature.log`, `badging.log`, `tests.log`, `artifact.json`.
`artifact.json` содержит APK/native-source SHA-256 и хеши критичных входных файлов.

SHA-256 APK:

```text
d3a30894f1ebde07e10b1f039d73b231e9edee2bee9db84c40ee1fa0124c8f03
```

SHA-256 сертификата:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

## Ограничения

**На Android-устройстве APK не запускался.** Это подписанный release-кандидат,
не опубликованный и не прошедший device validation релиз. Перед публикацией нужны
проверки установки поверх предыдущего APK, входа/БД, музыки профиля на живом аккаунте,
виджетов/изоляции, speech/captions, плагинов, звонков/Bluetooth, камеры, папок,
жестов и WebSocket. Доступность YouTube Music/SoundCloud/источников текстов
зависит от сети, региона и внешних API. Подпись и тесты не гарантируют отсутствие
runtime-ошибок на конкретном телефоне.
