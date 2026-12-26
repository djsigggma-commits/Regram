# re:gram 13.2.3.1 — подписанный release APK

- APK: [`regram-v13.2.3.1(13020301)-release-arm64-v8a.apk`](<../artifacts/regram-v13.2.3.1(13020301)-release-arm64-v8a.apk>).
- Размер: **84 501 863 байта (80,59 MiB)**.
- Пакет: `app.regram.android`.
- `versionName=13.2.3.1`, `versionCode=13020301` — выше предыдущего `13020300`.
- ABI: **arm64-v8a**, minSdk 24 (Android 7.0), targetSdk 36, compileSdk 37.
- Основа: exteraless 13.2.2 / `31a35e4683fb420ee782cdd32f36aea812bf756c`, Telegram layer 233.
- Release, `debuggable` отсутствует; R8 code/resource shrinking включены.

SHA-256 APK (также в соседнем `.apk.sha256`):

```text
a42df14bf9ebed3d6b3de08249aa6d9b6c58a485c27c50859c6465dd4d4dbb45
```

SHA-256 сертификата подписи:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

Сертификат совпадает с предыдущим APK 13.2.3. Старые APK не перезаписывались.
Версия повышена отдельной revision на той же Telegram-основе; историческая
отметка `REGRAM_LEGACY_VERSION=1.4.8.9` не менялась.

## Что вошло

Текущее рабочее дерево проекта, включая уже существовавшие локальные изменения
настроек, музыкальную библиотеку, плавающую панель, совместимость Custom Profile
и исправления жеста «Назад». Также включён последний
[проход оптимизации и багфиксов](PERFORMANCE_13.2.3.md):

- объединение чтений музыкальной БД, транзакции, миграция схемы 1 → 2,
  индекс порядка плейлистов и двухстрочное перемещение трека;
- отсутствие перестроения музыкальных каруселей на play/pause, ускорение
  рекомендаций, поиска и пагинации;
- исправление гонки удаления офлайн-копии и остановка копирования при logout;
- повторное использование drawable вкладок;
- отдельная очередь разбора аудиометаданных, исправленные TTL, retry и
  callback delivery обложек.

Функции, Python runtime, JNI и движок плагинов не удалялись. Это не обещание
прироста FPS или уменьшения расхода батареи без замеров на устройстве.

## Сборка

Использованы локальные credentials и release-keystore, без компиляционных
заглушек. Проверка `tools/check_build_env.py --release` прошла. Сборочная копия:
`~/projects/regram`, Gradle 9.7.1, JDK 21, NDK 27.2.12479018, Python 3.11.
Нативные библиотеки Telegram/WidgetSandbox и Chaquopy собраны для arm64-v8a.

```sh
NATIVE_TARGET=arm64-v8a \
CHAQUOPY_BUILD_PYTHON="$HOME/.local/share/pythons/python/bin/python3.11" \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

**BUILD SUCCESSFUL in 10m 12s**, 290 actionable tasks:
44 executed, 4 from cache, 242 up-to-date. Mapping в Crashlytics не загружался;
публикация APK не выполнялась. Предупреждения upstream C/C++, deprecated API,
ресурсов без default и R8 service metadata не блокировали сборку.

## Проверки готового файла

- `tools/verify_release_apk.py --abi arm64-v8a`: успешно — package, ABI,
  Chaquopy assets, подпись, FFmpeg JNI declarations в DEX после R8 и
  соответствие нативной таблицы TgNet исходникам.
- `apksigner verify --verbose --print-certs`: успешно; сертификат сравнен
  с предыдущим подписанным APK.
- `aapt dump badging`: проверены версия/код, package, min/target SDK,
  единственный ABI и отсутствие `application-debuggable`.
- `zipalign -c -P 16 4`: успешно.
- Все **19** библиотек в `lib/arm64-v8a/`: ELF64/AArch64,
  выравнивание всех LOAD-сегментов не меньше 16 KiB.
- `sha256sum -c`: успешно после копирования APK в `artifacts/`.
- Полный host-suite после повышения версии: **570 passed, 30 skipped,
  27 subtests passed** за 99.99 s. Пропущенные проверки не считаются пройденными.

Логи: `reports/release-13.2.3.1/` — `build.log`, `tests.log`, `verify.log`,
`badging.log`, `signing.log`, `previous-signing.log`, `zipalign.log`,
`native-elf.json`. Exit status сборки и тестов — 0.

## Ограничения

**На устройстве APK не запускался.** Не проверены фактическая установка поверх
предыдущей версии, сохранение пользовательских данных, миграция БД на Android,
вход, push, звонки, плагины, воспроизведение и поведение на Samsung. Совпадение
подписи и больший код версии обеспечивают необходимые условия для обновления,
но не заменяют его проверку на реальном устройстве. Это локальный релизный
кандидат, не опубликованный и не сертифицированный на устройствах выпуск.
