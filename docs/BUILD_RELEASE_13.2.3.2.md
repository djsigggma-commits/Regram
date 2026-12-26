# re:gram 13.2.3.2 — release APK с новым интерфейсом музыки

> **Обнаружена ошибка нажатий в музыке:** корневые строки отключались адаптером
> `RecyclerListView`; поиск и песни в списке не реагировали на тап.
> **Эта сборка не рекомендуется.** Используйте [13.2.3.3 с исправлением](BUILD_RELEASE_13.2.3.3.md).
> Исходные результаты автоматических проверок ниже сохранены как исторический отчёт;
> эти проверки не покрывали данный enabled-контракт.

- APK: [`regram-v13.2.3.2(13020302)-release-arm64-v8a.apk`](<../artifacts/regram-v13.2.3.2(13020302)-release-arm64-v8a.apk>).
- Размер: **84 506 499 байт (80,59 MiB)**.
- Пакет: `app.regram.android`.
- `versionName=13.2.3.2`, `versionCode=13020302` — выше предыдущего `13020301`.
- ABI: **arm64-v8a**, minSdk 24 (Android 7.0), targetSdk 36, compileSdk 37.
- Основа: exteraless 13.2.2 / `31a35e4683fb420ee782cdd32f36aea812bf756c`, Telegram layer 233.
- Release, без `debuggable`; включены R8 code/resource shrinking.

SHA-256 APK (также в соседнем `.apk.sha256`):

```text
142ee958cfb0db8f0caec920de170b878b99729524f36d345952b14bed19ce55
```

SHA-256 сертификата подписи:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

Сертификат совпадает с [предыдущим APK 13.2.3.1](BUILD_RELEASE_13.2.3.1.md).
Старые APK сохранены. Пакет и ключ подписи не менялись; revision увеличена для
обновления поверх предыдущего выпуска. Фактическая установка не проверялась.

## Что вошло

Текущее рабочее дерево, включая [редизайн вкладки «Музыка»](MUSIC_LIBRARY.md)
по предоставленным референсам:

- прокручиваемый крупный заголовок и круглая кнопка создания плейлиста;
- широкая строка поиска и градиентная карточка понравившихся;
- рециклируемые горизонтальные карусели недавних песен, плейлистов и рекомендаций
  с независимым сохранением позиции;
- сгруппированные строки треков с обложкой, исполнителем, длительностью,
  сердечком и меню;
- отдельный поиск с тремя источниками и единый скруглённый диалог плейлиста;
- локальная палитра текущей темы, системные отступы, мини-плеер и glass-источники
  нижней панели; защита жестов карусели от переключения родительских вкладок.

Используются реальные данные медиатеки, без демонстрационных треков. SoundCloud
и YouTube Music остаются официальными сайтами/веб-плеерами, а не нативными API-каталогами.
Сохраняются предыдущие [оптимизации и исправления](PERFORMANCE_13.2.3.md),
локальные изменения настроек, плавающей панели, Custom Profile и жеста «Назад».
Python runtime, JNI и движок плагинов не удалялись.

## Сборка

Release preflight `tools/check_build_env.py --release` прошёл. Использованы
локальные credentials, Firebase-конфигурация и release-keystore, без заглушек.
Сборочная копия: `~/projects/regram`. Gradle 9.7.1, JDK 21, NDK 27.2.12479018,
Python 3.11. Полная release-задача с native/Chaquopy; это не `NATIVE_TARGET=SKIP`
compile-check. Неизменившиеся нативные выходы переиспользованы после проверки
отпечатка исходников; CMake-задачи для arm64-v8a включены в сборку.

```sh
NATIVE_TARGET=arm64-v8a \
CHAQUOPY_BUILD_PYTHON="$HOME/.local/share/pythons/python/bin/python3.11" \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

**BUILD SUCCESSFUL in 4m 16s**, 290 actionable tasks:
23 executed, 2 from cache, 265 up-to-date. Mapping в Crashlytics не загружался;
публикация APK не выполнялась. Предупреждения о deprecated API, ресурсах без
default и R8 service metadata не блокировали сборку.

## Проверки готового APK

- `tools/verify_release_apk.py --abi arm64-v8a`: package, ABI, Chaquopy assets,
  подпись, FFmpeg JNI declarations в DEX после R8 и соответствие нативной
  таблицы TgNet текущим исходникам — успешно.
- `apksigner verify --verbose --print-certs`: успешно; сертификат совпадает
  с предыдущим подписанным APK 13.2.3.1.
- `aapt dump badging`: проверены package, версия/код, min/target SDK,
  единственный ABI и отсутствие `application-debuggable`.
- `zipalign -c -P 16 4`: успешно.
- Все **19** нативных библиотек: ELF64/AArch64, выравнивание всех
  LOAD-сегментов не меньше 16 KiB.
- `sha256sum -c`: успешно после копирования в `artifacts/`.
- Полный host-suite после повышения версии: **578 passed, 30 skipped,
  27 subtests passed** за 115.47 s. Пропущенные тесты не считаются пройденными.

Логи: `reports/release-13.2.3.2/` — `preflight.log`, `build.log`, `tests.log`,
`verify.log`, `badging.log`, `signing.log`, `previous-signing.log`, `zipalign.log`,
`native-elf.json`. Exit status сборки, тестов и основного APK-verifier — 0.

## Ограничения

**APK не запускался на Android-устройстве.** Компиляция и host-тесты не подтверждают
пиксельное совпадение с референсами, работу клавиатуры/жестов на конкретном телефоне,
установку с сохранением данных, вход, push, звонки, плагины и воспроизведение.
Доступность внешних веб-плееров зависит от сервиса, WebView, региона и подписки.
FPS, память и батарея не измерялись. Это локальный подписанный релизный кандидат,
не опубликованный и не сертифицированный на устройствах выпуск.
