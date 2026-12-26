# re:gram 13.2.3 — подписанный release APK

- APK: [`regram-v13.2.3(13020300)-release-arm64-v8a.apk`](<../artifacts/regram-v13.2.3(13020300)-release-arm64-v8a.apk>), 84 469 802 байта (80,6 MiB).
- Пакет: `app.regram.android`; `versionName=13.2.3`, `versionCode=13020300`.
- ABI: `arm64-v8a`. minSdk 24, targetSdk 36, compileSdk 37. R8 и сжатие ресурсов включены.
- Основа: [exteraless 13.2.2 / Actions 43392419710](BASE_43392419710.md), Telegram layer 233.

SHA-256 APK (также в соседнем `.apk.sha256`):

```text
207085095e1b0a022fc4c137c2d303c92f9fcefaa63e4a1729752ab5e5b3f774
```

## Что вошло

- Адаптивный значок re:gram в светлой и тёмной теме.
- Исправление фона под системной панелью после жеста «Назад» без отключения анимации.
- [API совместимости с Custom Profile 2.0](CUSTOM_PROFILE_COMPAT.md). Сам сторонний плагин не добавлен в APK.
- Независимые настройки карточек чатов и плавающей панели, обе выключены по умолчанию.
- Возможность скрыть вкладку «Плагины» без отключения движка или удаления входа из настроек.

## Сборка и проверки

- Gradle 9.7.1, JDK 21, NDK 27.2.12479018. Восстановлены закреплённые native-подмодули и вложенный QuickJS; собраны нативные библиотеки и Chaquopy для arm64-v8a.
- `NATIVE_TARGET=arm64-v8a ./gradlew :TMessagesProj:assembleRelease`: **BUILD SUCCESSFUL in 10m 32s**, 290 tasks. Сборка использовала локальный кэш с временным зеркалом Firebase; загрузка mapping в Crashlytics не выполнялась. Логи: `~/.cache/regram-release-1323/`.
- `tools/verify_release_apk.py --abi arm64-v8a`, `apksigner verify`, `zipalign -c -P 16 4` и `sha256sum -c`: успешно. Проверены package/version, отсутствие `debuggable`, ABI, FFmpeg JNI в DEX после R8, таблица регистрации TgNet, наличие Chaquopy и WidgetSandbox. В ресурсах сохранены оба режима адаптивного значка; в DEX присутствуют символы совместимости и плавающей панели.
- Сертификат APK Signature Scheme v2 совпадает с предыдущими сборками. SHA-256 сертификата: `d1e77b65db864980440f552dcfd6dc686c749c55150ae1da9699c40ef63c13ba`.
- Host-тесты: **541 passed, 31 skipped, 27 subtests passed**.

APK не публиковался и не запускался на устройстве. Установку поверх предыдущего выпуска, внешний вид Custom Profile и поведение жестов нужно проверить на Android.
