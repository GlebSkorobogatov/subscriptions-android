# I‑03 — Полный регрессионный прогон на Galaxy A55

**487/487 PASS на Android 17 / API 37.** Состав совпал с I‑02, все семь ранее падавших сценариев прошли.

## Исходное дерево

Ветка `codex/r8-launcher-icon`, HEAD `2096125ddd8ac803b16a93b1abbc4bfc651d4432`. До запуска Git показывал 20 изменённых отслеживаемых и 8 неотслеживаемых файлов. Все 28 SHA-256 совпали со снимком после F8b. Исходная проверка рабочего diff и индекса прошла. [Git до запуска](build/i03/git-status-before.txt), [HEAD](build/i03/git-head-before.txt), [исходные SHA-256](build/i03/worktree-sha256-before.txt).

Исторический A55 FINAL дал 480/487 PASS, I‑02 — 487/487 PASS. F8a и F8b подтвердили семь методов адресно и обновили шесть файлов `androidTest`. I‑03 проверяет полный набор на этом рабочем дереве по R-BASE-02 и инструментальной части T-REL-01. [A55 FINAL](build/i01a/A55_FINAL_REGRESSION.md), [I‑02](build/i02/A55_SEVEN_FAILURES_FIX.md), [F8a](A55_F8A_TEST_STABILITY.md), [F8b](A55_F8B_PRODUCTION_FIX.md).

## Устройство и команда

Физический Samsung Galaxy A55, Android 17 / API 37, загрузка завершена. Хост Windows с Temurin 21.0.7+6, Gradle 8.13, AGP 8.11.1, SDK Platform 36, Build Tools 35.0.0 и Platform Tools 37.0.1. ADB показал оба изолированных APK. Проверка манифестов подтвердила приложение `.f04test`, тестовый APK `.f04test.test` и `AndroidJUnitRunner` с целью `.f04test`. [Свойства устройства](build/i03/full-regression/device.json), [инструменты](build/i03/full-regression/toolchain.txt), [манифесты и SHA-256 APK](build/i03/full-regression/apk-badging.txt).

Фактическая команда сохранена вместе с локальным выбором A55 через `ANDROID_SERIAL`.

```powershell
.\gradlew.bat -Pf04DeviceTest=true --no-daemon --offline --console=plain --max-workers=2 -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.experimental.testOptions.uninstallIncompatibleApks=false :app:connectedDebugAndroidTest --stacktrace
```

[Полная команда с выбором устройства](build/i03/full-regression/command.txt), [журнал Gradle](build/i03/full-regression/connected.log).

## Состав до запуска

Из всех DEX инструментального APK извлечены аннотации `org.junit.Test`. Получено 487 методов и 487 уникальных пар класс/метод. Сравнение с JUnit XML I‑02 показало 0 добавленных и 0 отсутствующих пар. Все семь методов F8a/F8b присутствуют. Проверка исходников, DEX и доступной конфигурации Gradle не обнаружила отключающих аннотаций или фильтров запуска. Команда содержит один `:app:connectedDebugAndroidTest` без фильтра классов и методов. [Отчёт по DEX](build/i03/inventory/pre-run-inventory.json), [сверка конфигурации](build/i03/inventory/source-and-runner-audit.json).

## Результат полного прогона

Gradle завершился за 14 мин 50 с с кодом 0. JUnit XML содержит 487 уникальных пар в 59 классах, без дублей. Host logcat зафиксировал 487 стартов и 487 завершений. Сохранены 487 отдельных logcat и полный HTML-отчёт. SHA-256 инструментального APK совпал с APK, по которому проверялся состав до запуска. [JUnit XML](build/i03/full-regression/androidTest-results/connected/debug/TEST-SM-A556E%20-%2017-_app-.xml), [полный HTML-отчёт](build/i03/full-regression/androidTests/connected/debug/index.html), [logcat методов](build/i03/full-regression/androidTest-results/connected/debug/SM-A556E%20-%2017/), [события AndroidJUnitRunner](build/i03/full-regression/host-runner/test-runner-logcat.txt), [контрольные суммы](build/i03/full-regression/evidence-validation.json).

| Прогон | Всего | PASS | FAIL | skipped | initializationError |
| --- | ---: | ---: | ---: | ---: | ---: |
| A55 FINAL | 487 | 480 | 7 | 0 | 0 |
| I‑02 | 487 | 487 | 0 | 0 | 0 |
| I‑03 | 487 | 487 | 0 | 0 | 0 |

Относительно I‑02 все 487 результатов остались PASS, добавленных и удалённых пар нет. Относительно A55 FINAL 480 PASS сохранились, 7 FAIL перешли в PASS. Ранее успешные тесты и покрытие набора сохранены. [Сравнение JUnit](build/i03/comparison/summary.json), [результаты по методам](build/i03/comparison/method-results.csv).

## Семь первоначальных сценариев

| Сценарий | Метод | I‑03 |
| --- | --- | --- |
| Первый запрос уведомлений и отказ | `NotificationPermissionUiTest.firstSaveExplainsBeforeRuntimeRequestDenialDoesNotBlockOrRepeat` | PASS |
| Независимое восстановление уведомлений | `NotificationPermissionUiTest.zSystemBlockRetainsPendingReasonsAndGrantReconciles` | PASS |
| Крупный шрифт и Save при открытой IME | `AccessibilityUiTest.enlargedFontKeepsFormsDialogsHistoryArchiveAndReminderActionsReachable` | PASS |
| Скрытие и возврат нижней навигации | `ArchiveSettingsRedesignUiTest.aboutShowsVersionAndDataInfoWithoutFakeBackupActionOrIsland` | PASS |
| Системный Photo Picker и приватная копия | `R5aEditorUiTest.photoPickerSelectsSyntheticImageWhenAvailable` | PASS |
| Восстановление с пользовательским периодом | `R5bLifecycleUiTest.archiveReturnsHomeAndCustomRestoreKeepsUuidAppearanceAndPeriod` | PASS |
| Координатный тап по YEAR и сохранение периода | `UxOverlapF5Test.coordinateTapOnYearAndPersistenceAfterActivityRecreation` | PASS |

Новых падений, ошибок инфраструктуры или повторных запусков не было. [Сверка семи методов](build/i03/comparison/focus-seven.csv), [диагностика, снимки и семантика](build/i03/full-regression/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/).

## Устройство и рабочее дерево после прогона

Тесты временно изменили `font_scale` и строковое значение `animator_duration_scale`. Исходные значения восстановлены. Параметры поворота совпали с исходными, разрешение уведомлений и снимок состояния каналов изолированного пакета также совпали. Установленная инструментальная сборка по-прежнему нацелена на `.f04test`. [Настройки до](build/i03/full-regression/settings-before.json), [после тестов](build/i03/full-regression/settings-after-tests.json), [после восстановления](build/i03/full-regression/settings-final.json), [итоговые пакеты](build/i03/full-regression/installed-packages.txt).

Ветка и HEAD совпали с исходными до начала синхронизации I‑04. Все 28 исходных файлов совпали по SHA-256. В рабочем дереве появился только этот отчёт. `git diff --check` и `git diff --cached --check` прошли. [Git после](build/i03/git-status-after.txt), [итоговый HEAD](build/i03/git-head-after.txt), [SHA-256 после](build/i03/worktree-sha256-after.txt).

Прогон подтверждает инструментальный набор на A55. Другие версии Android, ручная приёмка и отдельные JVM и lint в I‑03 имеют статус NOT RUN. Ссылки на каталоги `build/` ведут к локальным доказательствам, которые хранятся вне Git.
