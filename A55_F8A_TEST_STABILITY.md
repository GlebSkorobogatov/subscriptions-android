# F8a — Стабилизация Android UI-тестов на Galaxy A55

**F8a завершён.** На Galaxy A55 каждый из четырёх методов прошёл отдельно, затем все четыре прошли совместно.

## Исходная точка

Ветка `codex/r8-launcher-icon`, HEAD `2096125ddd8ac803b16a93b1abbc4bfc651d4432`. До работы было 20 изменённых отслеживаемых и 6 неотслеживаемых файлов, индекс пуст. Хеши всех 26 файлов совпали со снимком после I‑02. Отчёт A55 FINAL фиксирует 480/487 PASS, а последующий отчёт I‑02 — 487/487 PASS на исходном для F8a рабочем дереве. Оба результата исторические. [A55 FINAL](build/i01a/A55_FINAL_REGRESSION.md), [I‑02](build/i02/A55_SEVEN_FAILURES_FIX.md), [Исходный статус Git](build/f8a/git-status-before.txt), [Исходные SHA-256](build/f8a/worktree-sha256-before.txt).

## Диагностика

| ID и метод | Причина и классификация | Требования и проверки |
| --- | --- | --- |
| F8a‑01 `firstSaveExplainsBeforeRuntimeRequestDenialDoesNotBlockOrRepeat` | Предусловие окружения. У переиспользованного тестового пакета уже было выдано `POST_NOTIFICATIONS`. Исходный метод остановился на `expected -1, actual 0` до проверки объяснения и системного диалога. | R-NOT-04, T-NOT-05 |
| F8a‑02 `zSystemBlockRetainsPendingReasonsAndGrantReconciles` | Межтестовая зависимость. Исходный метод ожидал отказ из предыдущего метода и остановился на выданном разрешении до сценария накопления и восстановления. | R-NOT-02/03/04, T-NOT-03/05 в части блокировки и согласования после выдачи доступа |
| F8a‑03 `aboutShowsVersionAndDataInfoWithoutFakeBackupActionOrIsland` | Ожидание теста расходилось с UX. После прокрутки к сведениям о версии тест ожидал видимый островок. `SettingsDemo` использует `TrackerRootChrome`, который скрывает панели при достаточном вертикальном пользовательском скролле вниз и возвращает их при обратном движении. | R-UI-01/07/08, T-UI-01/06/07 |
| F8a‑04 `coordinateTapOnYearAndPersistenceAfterActivityRecreation` | Предусловие видимости. Предшествующее движение списка штатно скрыло нижний островок. Историческая геометрия островка по вертикали была 2376–2556 px при нижней границе viewport 2340 px. Тап передал `DOWN/UP` и выбрал YEAR, но требуемая геометрия с видимым островком и последующее пересоздание в том запуске не были подтверждены. | R-STAT-02, R-UI-07/09, T-UI-05/07, T-STAT-07 в части переключения периода |

[Исходные стеки](build/i01a/a55-final-regression-evidence/android-first-failure-stacks.txt), [историческая трасса, снимки и семантика YEAR](build/i01a/a55-final-regression-evidence/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i01a-f5/year/).

## Изменения

- `NotificationPermissionUiTest.kt`. Перед каждым методом проверяется фактическая запись разрешения текущего Android-пользователя. Для изолированного пакета разрешение приводится к состоянию отказа с доступным системным запросом. После метода восстанавливаются исходные выдача и флаги запроса. Первый метод проверяет видимое объяснение, системный диалог, фактический отказ и ещё одно подходящее сохранение без повтора. Второй независимо проверяет блокировку, непустой набор причин `PENDING`, фактическое системное уведомление после выдачи доступа и перевод тех же идентификаторов в `DELIVERED`.
- `ArchiveSettingsRedesignUiTest.kt`. Прокручиваемый тестовый viewport позволяет выполнить явные встречные свайпы. Сценарий проверяет начальную видимость, скрытие островка и возврат с рабочим переходом к подпискам. Отдельно проверяются видимая версия и видимый текст о локальных данных без действия резервного копирования.
- `UxOverlapF5Test.kt`. Для основного касания проверяются полностью видимые границы островка и YEAR, отсутствие перекрытия и исходный выбор MONTH. Тап остаётся координатным, с проверкой обработанных `DOWN/UP` в той же точке. Сохранены дополнительная проверка после свайпа, сверка DataStore и восстановление YEAR после пересоздания Activity.

## Сборка и статические проверки

Windows, Temurin 21.0.7+6, Gradle 8.13, AGP 8.11.1, SDK Platform 36, Platform Tools 37.0.1. Gradle работал офлайн. Для устройства использовался только вариант `-Pf04DeviceTest=true`. По манифестам APK подтверждены изолированное приложение `.f04test`, APK `.f04test.test` и цель AndroidJUnitRunner `.f04test`. [Команда Gradle](build/f8a/static-command.txt), [журнал](build/f8a/static.log), [манифесты и SHA-256 APK](build/f8a/02-notification-recovery-a55/apk-badging.txt).

| Проверка | Статус |
| --- | --- |
| `:app:assembleDebug` | PASS, Gradle подтвердил актуальный изолированный APK |
| `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebugAndroidTest` | PASS, новый APK тестов собран |
| `:app:lintDebug` | PASS, код Gradle 0 |
| `:app:testDebugUnitTest --rerun` | PASS, 429 выполнено, 0 падений, 0 пропусков. [Команда](build/f8a/jvm-command.txt), [журнал](build/f8a/jvm.log), [сводка JUnit](build/f8a/jvm-results.json) |

## Отдельные запуски на Galaxy A55

Android 17 / API 37. Каждый запуск фильтровал один метод через `-Pandroid.testInstrumentationRunnerArguments.class=<класс>#<метод>` и выполнял `:app:connectedDebugAndroidTest`. Каталоги каждого прогона содержат точную команду, Gradle log, JUnit XML и logcat метода.

| ID | Результат | Доказательства |
| --- | --- | --- |
| F8a‑01 | PASS, 1 из 1. Вход с выданным разрешением, действительный системный отказ, обе записи сохранены. | [Прогон](build/f8a/01-notification-denial-a55/), [снимки объяснения и запроса Android](build/f8a/01-notification-denial-a55/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/f8a/notification-permission/) |
| F8a‑02 | PASS, 1 из 1. Запущен первым отдельно. После выдачи разрешения фактическое уведомление опубликовано с сохранением идентификаторов причин. | [Прогон](build/f8a/02-notification-recovery-a55/) |
| F8a‑03 | PASS, 1 из 1. Островок исчез после прямого свайпа и вернулся после обратного. Версия и сведения о данных прошли отдельные проверки видимости. | [Прогон](build/f8a/03-settings-navigation-a55/), [снимки и семантика настроек](build/f8a/03-settings-navigation-a55/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/f8a/settings-about/) |
| F8a‑04 | PASS, 1 из 1. При выбранном MONTH и видимом островке касание `(598, 1925)` попало в YEAR. Activity обработала оба события. YEAR подтверждён в DataStore и после пересоздания. | [Прогон](build/f8a/04-year-coordinate-a55/), [трасса касаний](build/f8a/04-year-coordinate-a55/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i01a-f5/year/trace.txt), [снимки и семантика](build/f8a/04-year-coordinate-a55/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i01a-f5/year/) |

## Независимость тестов уведомлений

F8a‑02 прошёл первым, с исходным отказом, в отдельном запуске AndroidJUnitRunner. F8a‑01 прошёл следующим, в отдельном запуске с заранее выданным разрешением только тестовому пакету. `F8aPermission` в logcat F8a‑01 фиксирует переход `granted=true → false` перед сценарием и восстановление `granted=true` в teardown. Внешняя проверка затем возвращает исходный отказ и сравнивает всю запись разрешения с исходной. [Исходная запись](build/f8a/granted-seed-original.txt), [предусловие F8a‑01](build/f8a/granted-seed-ready.txt), [после восстановления](build/f8a/granted-seed-final.txt).

## Совместный запуск на Galaxy A55

PASS, 4 из 4. В одном процессе AndroidJUnitRunner методы прошли в порядке F8a‑01 → F8a‑02 → F8a‑03 → F8a‑04. Оба метода уведомлений записали собственные подготовку и восстановление разрешения. Во всех пяти прогонах Gradle завершился с кодом 0. JUnit подтвердил 8 выполнений четырёх методов, 0 падений, 0 ошибок и 0 пропусков. Фильтры пяти запусков совпали с наборами методов в JUnit XML. [Сводка](build/f8a/targeted-a55-results.json), [JUnit XML совместного прогона](build/f8a/joint-four-a55/androidTest-results/connected/debug/TEST-SM-A556E%20-%2017-_app-.xml), [фактический порядок из logcat](build/f8a/joint-four-a55/host-failure-screens/test-runner-logcat.txt), [команда](build/f8a/joint-four-a55/command.txt).

## Сохранность и ограничения

Итоговая запись `POST_NOTIFICATIONS` совпала с исходной записью изолированного пакета, включая флаги. В каждом прогоне сверены масштаб шрифта, масштаб анимаций и параметры поворота. Операции установки и работы с разрешением касались только тестовых APK. [Разрешение до](build/f8a/permission-before.txt), [разрешение после](build/f8a/permission-after.txt), [манифесты установленных пакетов](build/f8a/joint-four-a55/installed-packages.txt).

Ветка и HEAD совпадают с исходными, индекс пуст. Из исходных 26 изменённых и неотслеживаемых файлов 23 совпали по SHA-256. Три описанных файла `androidTest` расширяют уже внесённые изменения, а в статусе появился этот отчёт. `git diff --check` и `git diff --cached --check` — PASS. [Git после](build/f8a/git-status-after.txt), [SHA-256 после](build/f8a/worktree-sha256-after.txt), [сверка изменившихся путей](build/f8a/worktree-delta.txt).

Результат F8a относится к A55 и Android 17 / API 37. Другие API, ручная приёмка, GitHub Actions и полный набор из 487 Android-тестов в этом этапе имеют статус NOT RUN. F8b и следующий полный регрессионный прогон относятся к отдельно поручаемому этапу.
