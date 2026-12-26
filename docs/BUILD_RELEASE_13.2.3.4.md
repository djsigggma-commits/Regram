# re:gram 13.2.3.4 — нативная музыка вместо WebView

- APK: [`regram-v13.2.3.4(13020304)-release-arm64-v8a.apk`](<../artifacts/regram-v13.2.3.4(13020304)-release-arm64-v8a.apk>).
- Размер: **90 424 859 байт (86,24 MiB)**.
- Package `app.regram.android`, `versionName=13.2.3.4`, `versionCode=13020304`.
- arm64-v8a; minSdk 24, targetSdk 36, compileSdk 37; без debuggable.
- Основа exteraless 13.2.2 / `31a35e4683fb420ee782cdd32f36aea812bf756c`, layer 233.

## Изменения

По предоставленной записи и исходникам [MargyGram](https://git.narez.xyz/narezany/MargyGram)
вместо веб-плееров реализованы нативные поиск и воспроизведение:

- нативные результаты SoundCloud и YouTube Music с обложкой, исполнителем,
  длительностью, сердечком и меню;
- Python/yt-dlp из MargyGram адаптирован под существующий Chaquopy runtime;
  зависимость зафиксирована как `yt-dlp==2026.11.23`;
- получение локального файла перед воспроизведением, без browser/WebView;
- Android MediaExtractor/MediaMuxer оставляют аудио из комбинированного MP4
  без перекодирования, если YouTube не отдаёт отдельную звуковую дорожку;
- общий MediaController, полноэкранный плеер и мини-плеер прямо в поиске;
- внешние треки участвуют в локальных лайках, истории, плейлистах и закреплении
  офлайн; реальная музыка чатов и прежняя SQLite-схема сохранены;
- устаревшие поисковые callbacks и завершения загрузок не заменяют новый выбор;
  пауза/остановка отменяют отложенный старт, logout изолирует завершение сеанса;
- внешние фиктивные document id не передаются Telegram FileLoader/streamer,
  не используются для перехода в чат или server-side пересылки.

Происхождение, лицензия, политика кэша и ограничения: [MUSIC_ONLINE.md](MUSIC_ONLINE.md).
Это перенос музыкального подключения, не всех функций MargyGram: внешние аккаунты,
DRM, Chromecast, серверное радио и загрузка внешнего файла в Telegram-профиль
не портированы. До холодного старта файл загружается целиком, это не мгновенный
сетевой streaming. При ошибке источник не подменяется веб-плеером.

## Сборка

Release preflight прошёл; использованы существующие локальные credentials,
Firebase-конфигурация и release-keystore. Без compile-only заглушек.

```sh
NATIVE_TARGET=arm64-v8a \
CHAQUOPY_BUILD_PYTHON="$HOME/.local/share/pythons/python/bin/python3.11" \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

Финальная сборка с мини-плеером поиска: **BUILD SUCCESSFUL in 3m 57s**,
290 tasks: 16 executed, 274 up-to-date. Предварительная сборка с обновлением
Python requirements — 6m 14s (лог `build-before-search-mini.log`);
она не выдавалась пользователю отдельным APK.
R8 code/resource shrinking, native и Python runtime включены. Неизменившиеся
native-выходы переиспользованы после проверки отпечатка исходников.
Mapping в Crashlytics не загружался; APK не публиковался.

## Проверки

- Release Java/Kotlin/R8/package — успешно.
- `tools/verify_release_apk.py`: package, ABI, Chaquopy, подпись, post-R8 FFmpeg
  JNI и соответствие TgNet регистрации исходникам — успешно.
- `aapt`: версия/код, пакет, SDK, ABI и отсутствие debuggable подтверждены.
- `apksigner`: успешно; сертификат совпадает с предыдущим APK 13.2.3.3.
- `zipalign -c -P 16 4`: успешно.
- Все **19** native-библиотек — ELF64/AArch64, LOAD alignment >=16 KiB.
- Вложенные Chaquopy-архивы проверены: есть `regram_music_online` и `yt_dlp`
  (1063 соответствующих entry). Присутствие зависимостей не означает проверки
  их исполнения на Android.
- SHA-256 скопированного APK проверен.
- Полный финальный host-suite без параллельной Gradle-сборки:
  **598 passed, 30 skipped, 27 subtests passed**, 102.38 s.
- Предыдущий параллельный прогон дал 597 passed / 1 failed: неизменявшийся
  Termux transport test получил `ConnectException` на localhost после смены токена.
  Логи сохранены как `tests-concurrent-build.log` / `.exit`; Termux-код и его
  тест не ослаблялись. Последующий полный прогон прошёл. Пропущенные тесты
  не считаются пройденными.
- Отдельный live smoke на ПК: реальный поиск `#19 aphex twin` и загрузка первого
  результата обоих источников, аудио подтверждено ffprobe. Детали и пределы
  этой проверки — [MUSIC_ONLINE.md](MUSIC_ONLINE.md).

SHA-256 APK:

```text
fd609fec3d7ecd1e6f00ee1f661079c0f238fdae56f7e86bed9eaff4352017d4
```

SHA-256 сертификата:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

Логи: `reports/release-13.2.3.4/` и `reports/native-music/`.
Финальные `build.exit`, `tests.exit`, `verify.exit` — 0.
Старые APK не перезаписывались. Размер вырос из-за native online adapter /
пакета yt-dlp; это не debloat-релиз.

## Ограничения проверки

**На Android-устройстве эта сборка не запускалась.** Не проверены фактическая
установка поверх 13.2.3.3 с сохранением данных, нажатия/клавиатура, Android remux,
фон/экран блокировки, аудиофокус, переходы очереди и офлайн после перезапуска.
Host-сетевые пробы и автоматические тесты не заменяют эти сценарии.
Доступность сторонних сервисов зависит от региона, сети и изменений их API.
