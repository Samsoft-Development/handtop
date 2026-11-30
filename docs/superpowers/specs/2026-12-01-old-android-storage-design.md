# Android 8–10: падение при запуске и доступ к памяти телефона

Дата: 2026-12-01. Статус: утверждено пользователем (вариант «А», «начинай с падения»). Короткое описание.

## Зачем

0.4.0 опубликована, README и Discord обещают «Android 8.0 or newer». Но `LinuxEnv.hasStorageAccess()`
зовёт `Environment.isExternalStorageManager()` — функцию Android 11 (API 30) — без проверки версии.
Её вызывает `LinuxBookmarks.update` из `LinuxEnv.startServices` при каждом запуске, когда Linux
установлен, а ещё «Файлы», терминал Linux, `OpenBus` и настройки. На Android 8–10 это
`NoSuchMethodError`: HandTop падает сразу при старте. На этих версиях нет и экрана «Доступ ко всем
файлам» (`ACTION_MANAGE_*_ALL_FILES_ACCESS_PERMISSION` — тоже API 30).

## Цели

- На Android 8–10 HandTop не падает.
- На Android 8–10 «Файлы» и Linux видят память телефона, как на новых: доступ даёт старое
  разрешение «Память» (`READ_/WRITE_EXTERNAL_STORAGE`, диалог Android); на Android 10 ещё нужен
  `requestLegacyExternalStorage`.
- Android 11+ — без изменений («Доступ ко всем файлам»).
- После выдачи доступа открытые «Файлы» сами показывают папку (сейчас остаётся «нет доступа» до
  перехода).
- lint: ноль ошибок `NewApi` (это и есть проверка «функция слишком новая для старого Android»):
  кроме `LinuxEnv`, код кадров Wayland (`Surface.kt` → `HardwareFrames`, API 29) — он защищён
  проверкой версии при выполнении, но lint этого не видит.

## Не цели

Утечка при смене темы, прочие замечания lint, обновление библиотек — в уборку позже (план
«середина», пользователь выбрал срезать путь к box64/Wine).

## Подходы

1. Старое разрешение «Память» на Android 8–10 — **выбрано**: «Файлы» и Linux работают как на новых.
2. Только защита от падения (на 8–10 «нет доступа») — отвергнуто: «Файлы» без памяти телефона почти
   бесполезны.

## Как

- `StorageAccess.permissionsFor(sdk)`: на API < 30 — `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`;
  на 30+ — пусто (там экран «Доступ ко всем файлам»).
- `LinuxEnv.hasStorageAccess(context)`: 30+ — `isExternalStorageManager()`; ниже — все разрешения из
  `permissionsFor` выданы. `requestStorageAccess(context)`: 30+ — как сейчас; ниже —
  `Activity.requestPermissions` (Activity — из цепочки `ContextWrapper`).
- Манифест: `WRITE_EXTERNAL_STORAGE` с `maxSdkVersion="29"`; `requestLegacyExternalStorage="true"`.
- `DesktopActivity.onResume` (диалог разрешения и экран настроек возвращают сюда) обновляет и
  окна «Файлов», которые показывают «нет доступа».
- Тексты `settings_storage_text`, `files_no_access` (en, ru) — без названия экрана Android 11.
- `Surface`: кадры за интерфейсом без требований API; `HardwareFrames` создаётся только после явной
  проверки `SDK_INT >= Q`.

## Проверка

Android 8–10 вживую проверить нельзя: APK только arm64, эмуляторы этих версий arm64 не запускают.
Поэтому: тесты (граница версий, манифест), lint (ноль `NewApi`), S24 (Android 16) — доступ к памяти,
`/sdcard` в Linux и «Файлы» работают как раньше.
