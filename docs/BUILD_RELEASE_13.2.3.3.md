# re:gram 13.2.3.3 — исправление нажатий в музыке

- APK: [`regram-v13.2.3.3(13020303)-release-arm64-v8a.apk`](<../artifacts/regram-v13.2.3.3(13020303)-release-arm64-v8a.apk>).
- Размер: **84 506 431 байт (80,59 MiB)**.
- Пакет: `app.regram.android`, `versionName=13.2.3.3`, `versionCode=13020303`.
- arm64-v8a, minSdk 24, targetSdk 36, compileSdk 37; без `debuggable`.
- Основа: exteraless 13.2.2 / `31a35e4683fb420ee782cdd32f36aea812bf756c`, layer 233.

## Причина и исправление

На пользовательской записи экрана видно, что песни в основном списке и поиск
не реагируют на нажатия, хотя обложки карусели запускают воспроизведение.
После подключения glass в 13.2.3.2 корневой список стал `RecyclerListView`, но
адаптер остался обычным `RecyclerView.Adapter`. Настоящая attach-политика этого
компонента отключает корневые строки такого адаптера через `setEnabled(false)`.

Адаптер `MusicActivity` переведён на `RecyclerListView.SelectionAdapter` с
`isEnabled = true`. Существующие обработчики нажатий/удержаний строк и дочерних
кнопок сохранены. Синтетические item taps `RecyclerListView` остаются отключены,
чтобы не конкурировать с этими обработчиками. Поисковый экран использует обычный
`RecyclerView` и в этой замене адаптера не нуждается.

Добавлен JVM-регрессионный тест с **реальным** методом
`RecyclerListView.onChildAttachedToWindow` и фактическим наследованием адаптера
музыки. До исправления: `AssertionError: search disabled on attach 0`.
После: строки включены, в том числе при повторном присоединении; отрицательный
контроль с обычным адаптером по-прежнему воспроизводит отключение.
Это проверка enabled/accessibility-контракта с doubles представлений, а не
Android touch/instrumentation-тест. Подробнее: [музыкальная библиотека](MUSIC_LIBRARY.md).

## Сборка и проверки

Release preflight прошёл. Использованы существующие локальные credentials,
Firebase-конфигурация и release-keystore, без заглушек. Подпись не менялась.

```sh
NATIVE_TARGET=arm64-v8a \
CHAQUOPY_BUILD_PYTHON="$HOME/.local/share/pythons/python/bin/python3.11" \
./tools/build.sh -Dorg.gradle.jvmargs=-Xmx10g --max-workers=8 \
  :TMessagesProj:assembleRelease \
  -x :TMessagesProj:uploadCrashlyticsMappingFileRelease
```

**BUILD SUCCESSFUL in 4m 8s**: 290 tasks, 22 executed, 268 up-to-date.
Полная release-задача, R8 code/resource shrinking и native/Chaquopy включены;
неизменившиеся native-выходы переиспользованы после проверки отпечатка исходников.
APK и mapping не публиковались, mapping в Crashlytics не загружался.

- Полный host-suite: **579 passed, 30 skipped, 27 subtests passed**, 118.22 s.
  Пропущенные тесты не считаются пройденными.
- `tools/verify_release_apk.py`: package, ABI, Chaquopy assets, подпись,
  FFmpeg JNI в DEX после R8 и нативная регистрация TgNet — успешно.
- `apksigner`: успешно; сертификат совпадает с APK 13.2.3.2.
- `aapt`: подтверждены версия/код, пакет, SDK, arm64-v8a, отсутствие debuggable.
- `zipalign -c -P 16 4`: успешно.
- Все **19** native-библиотек — ELF64/AArch64 с LOAD alignment >= 16 KiB.
- SHA-256 после копирования в `artifacts/` проверен.

SHA-256 APK:

```text
1ac7dc5e479c98226b99332b865c353616f5682549fda10d7a969fa382fcb1b1
```

SHA-256 сертификата:

```text
d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba
```

Логи: `reports/release-13.2.3.3/`; отрицательный/положительный прогон регрессии:
`reports/music-tap-fix/`. Exit status сборки, полного suite и APK-verifier — 0.
Предыдущие APK не перезаписывались; **13.2.3.2 с известным дефектом нажатий
не рекомендуется устанавливать**.

## Ограничения

Подключённого Android-устройства нет. Исправление причины подтверждено исходниками,
исполняемой attach-регрессией и release-компиляцией, но реальные жесты и нажатия,
клавиатура, установка с сохранением данных и работа аудио на телефоне после
исправления ещё не проверены. Другие визуальные/поведенческие проблемы нельзя
считать устранёнными только на основании этого исправления и host-тестов.
