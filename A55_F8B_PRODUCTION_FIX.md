# F8b — Проверка трёх сценариев на Galaxy A55

**F8b завершён.** На финальной сборке все три сценария прошли отдельно и совместно. Воспроизведённый сбой подготовки касания MONTH устранён в `androidTest`.

## Исходная точка

Ветка `codex/r8-launcher-icon`, HEAD `2096125ddd8ac803b16a93b1abbc4bfc651d4432`. До работы в Git было 20 изменённых отслеживаемых и 7 неотслеживаемых файлов. Все 27 SHA-256 совпали с окончанием F8a. A55 FINAL зафиксировал исходные падения, I‑02 — 487/487 PASS на исправленном дереве. Результаты обоих прогонов исторические. [Git до F8b](build/f8b/git-status-before.txt), [исходные SHA-256](build/f8b/worktree-sha256-before.txt), [A55 FINAL](build/i01a/A55_FINAL_REGRESSION.md), [I‑02](build/i02/A55_SEVEN_FAILURES_FIX.md), [F8a](A55_F8A_TEST_STABILITY.md).

## Диагностика

| Сценарий | Причина и классификация | Требования и проверки |
| --- | --- | --- |
| F8b‑01 · `enlargedFontKeepsFormsDialogsHistoryArchiveAndReminderActionsReachable` | **Тестовый хост, исправлен в I‑02.** Открытая системная IME передавала inset полного окна в контейнер 360 × 480 dp. При расчёте `Scaffold` область редактора и границы кнопки стали нулевыми. I‑02 применил и потребил inset в полноразмерной обёртке до ограничения viewport. Production-редактор держит основное действие отдельно от прокручиваемого тела формы. | R-BASE-02, R-SUB-06, R-UI-09, T-UI-04/08 |
| F8b‑02 · `photoPickerSelectsSyntheticImageWhenAvailable` | **Совместимость androidTest с Picker, исправлена в I‑02.** В исходной трассе касание выбрало миниатюру, а системный Picker остался открыт. I‑02 обнаружил отдельное действие подтверждения, выполнил его и проверил возврат управления, совпадение изображения в редакторе и приватную копию после удаления исходника и пересоздания Activity. В приложении `PickVisualMedia(ImageOnly)` передаёт возвращённый URI в импорт через `ContentResolver`. | R-SUB-05, R-DATA-01, T-ASSET-01 |
| F8b‑03 · `archiveReturnsHomeAndCustomRestoreKeepsUuidAppearanceAndPeriod` | **Исходная причина закрытия диалога недоказуема по сохранённой трассе.** После ввода `1` и появления IME окно потеряло фокус и было отсоединено прежде, чем Activity остановилась. Точного маршрута касания и дерева в точке падения нет. Выбор единицы сам по себе обновляет поле существующей формы, а `frequency_custom` существует внутри окна. I‑02 проверил реальную видимость MONTH перед нажатием, обработал объяснение после первого сохранения и ожидал конкретных результатов Back. Также проверил сохранённые `6 MONTH`, UUID и оформление после пересоздания. | R-SUB-03, R-LIFE-03/04, R-UI-04/05, T-LIFE-03/04, T-UI-03/04 |

[Исходные стеки](build/i01a/a55-final-regression-evidence/android-first-failure-stacks.txt), [нулевые границы в хосте до исправления](build/i02/a55-seven-failures-evidence/targeted-verification/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i02/save-at-double-font/save-with-ime-failure-summary.txt), [исходная трасса Photo Picker](build/i01a/a55-final-regression-evidence/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/r5a-picker-selection.txt), [трасса Picker после I‑02](build/i02/a55-seven-failures-evidence/full-regression/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/r5a-picker-selection.txt).

## Изменения

**Production.** По исходникам и сохранившимся доказательствам подтверждённых дефектов production в этих трёх точках не обнаружено.

**androidTest.**

- `AccessibilityUiTest.kt` проверяет реальное касание «Сохранить» с открытой IME, запись изменения для того же UUID и доступность основных полей и действий при масштабе 2×.
- `R5aEditorUiTest.kt` сохраняет безопасную выборку системной иерархии Picker для проверки отдельного подтверждения и снимки синтетического значка после импорта и повторного открытия. Действия выбора и импорта из I‑02 сохранены.
- `R5bLifecycleUiTest.kt` перед обоими касаниями MONTH дожидается видимой системной IME и при необходимости прокручивает именно форму восстановления пользовательским свайпом. Тест проверяет видимость, доступность касания и результат выбора. Снимки и семантика фиксируют форму, восстановленные детали, период и каталог после пересоздания. Проверки I‑02 сохранены.

## Финальные отдельные запуски на Galaxy A55

Все прогоны выполнены на Android 17 / API 37. Gradle отбирал каждый метод через `-Pandroid.testInstrumentationRunnerArguments.class=<класс>#<метод>` и запускал `:app:connectedDebugAndroidTest` с `-Pf04DeviceTest=true`. В каждом каталоге есть полная команда, JUnit XML и logcat метода. SHA-256 APK приложения совпал с F8a, инструментальный APK собран заново. [Подготовка APK](build/f8b/prepare-final.log), [идентификаторы и SHA-256 тестовых APK](build/f8b/01-save-with-ime-final/apk-badging.txt).

| Сценарий | Результат и доказательство |
| --- | --- |
| F8b‑01 | **PASS, 1 из 1.** В реальной конфигурации Activity `systemFontScale=2.0`. Нижняя граница Save была на 1118 px, верх IME — на 1154 px. После касания при открытой IME редактор закрылся и Room вернул прежний UUID с новым именем. Подпись, сумма, дата, каталог, выбор периода и вход в дополнительные параметры доступны при прокрутке. [Прогон](build/f8b/01-save-with-ime-final/), [снимок перед касанием и семантика](build/f8b/01-save-with-ime-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/f8b/save-at-double-font/) |
| F8b‑02 | **PASS, 1 из 1.** Logcat зафиксировал `PICK_IMAGES` и `selectionLimit=1`. Тест нашёл миниатюру по рисунку, нажал появившееся подтверждение и дождался возврата. Пиксели совпали с синтетическим источником в редакторе и после повторного открытия деталей с удалённым исходником. [Прогон](build/f8b/02-system-picker-final/), [трасса действий](build/f8b/02-system-picker-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/r5a-picker-selection.txt), [исходная системная иерархия](build/f8b/02-system-picker-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/r5a-picker-opened-hierarchy.txt), [иерархия при подтверждении](build/f8b/02-system-picker-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/r5a-picker-confirmation-hierarchy.txt), [семантика и изображения](build/f8b/02-system-picker-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/) |
| F8b‑03 | **PASS, 1 из 1.** После ввода `1` и свайпа с открытой IME форма осталась открыта, а `frequency_custom` и `frequency_unit_MONTH` одновременно имели `selected=true`. Logcat фиксирует свайп перед обоими выборами MONTH. После сохранения проверены активный статус, прежний UUID, 640 ₽ и прогноз. После пересоздания подтверждены тот же UUID, режим «Другая», `6 MONTH` и выбранный исходный значок. [Прогон](build/f8b/03-custom-restore-final/), [снимки и Compose semantics](build/f8b/03-custom-restore-final/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i02/restore-custom-period/) |

## Что показали промежуточные повторы

Первый совместный запуск дал 3/3 PASS. Первый отдельный Picker прошёл по JUnit, но внешняя сверка отметила, что его существующий тестовый setup сохраняет масштаб анимаций как `1` вместо исходной записи `1.0`. Хост вернул точную запись и при повторном Picker подтвердил совпадение исходных и итоговых настроек. [Первый совместный прогон](build/f8b/joint-three/), [снимок настроек после первого Picker](build/f8b/02-system-picker/settings-final.json), [повтор отдельного Picker](build/f8b/02-system-picker-recheck/).

В повторном совместном прогоне F8b‑03 остановился **до** касания MONTH. Окно было открыто, `frequency_custom` выбран, поле показывало `1`, а MONTH существовал и был доступен для взаимодействия по семантике. Его видимая область после открытия IME была нулевой. Строка единиц оставалась ниже конца прокручиваемой формы на координате `y=995 px`. `performScrollTo()` сам по себе не обеспечил видимость в перестроившемся viewport. Это свежий сбой подготовки касания в тесте. Точная причина исторического закрытия диалога остаётся неизвестной. [Повтор со сбоем F8b‑03](build/f8b/joint-three-recheck/), [снимок и дерево перед касанием](build/f8b/joint-three-recheck/connected_android_test_additional_output/debugAndroidTest/connected/SM-A556E%20-%2017/i02/restore-custom-period/).

## Финальный совместный запуск на Galaxy A55

**PASS, 3 из 3.** JUnit подтвердил в одном запуске ровно три метода, 0 падений, 0 ошибок и 0 пропусков. Для обоих выборов MONTH журнал зафиксировал свайп при открытой IME. Вместе с отдельными запусками на финальном APK выполнено 6 проверок, все PASS. С учётом промежуточных прогонов выполнено 16 Android-тестов, 15 PASS и 1 FAIL до исправления тестового сценария. [Финальный JUnit XML](build/f8b/joint-three-final/androidTest-results/connected/debug/TEST-SM-A556E%20-%2017-_app-.xml), [logcat методов](build/f8b/joint-three-final/androidTest-results/connected/debug/SM-A556E%20-%2017/), [команда](build/f8b/joint-three-final/command.txt), [сводка финальных прогонов](build/f8b/targeted-a55-final-results.json), [все выполненные Android-тесты](build/f8b/android-junit-runs.json).

## Сборка, lint и JVM

Windows, Temurin 21.0.7+6, Gradle 8.13, AGP 8.11.1, SDK Platform 36, Platform Tools 37.0.1. Gradle работал офлайн. Финальная сборка проверена после инструментальных прогонов. [Команда](build/f8b/static-final-command.txt), [журнал](build/f8b/static-final.log).

| Проверка | Статус |
| --- | --- |
| `:app:assembleDebug` | PASS, изолированный APK актуален |
| `:app:compileDebugAndroidTestKotlin`, `:app:assembleDebugAndroidTest` | PASS, финальный инструментальный APK собран перед прогонами. [Журнал упаковки](build/f8b/prepare-final.log) |
| `:app:lintDebug` | PASS, финальный запуск Gradle завершился с кодом 0 |
| `:app:testDebugUnitTest --rerun` | PASS, 429/429 выполнено, 0 падений, 0 ошибок и 0 пропусков. [Сводка](build/f8b/jvm-final-results.json), [JUnit XML](build/f8b/jvm-final-xml/) |

## Сохранность и ограничения

Запуски использовали только `.f04test` и APK инструментальных тестов `.f04test.test`. Системный масштаб шрифта после проверки 2× возвращён к исходному значению. Итоговые параметры поворота, запись масштаба анимаций и разрешение уведомлений совпали с исходными. [Системный шрифт при отдельном тесте](build/f8b/system-font-final-run-active.txt), [итоговая сверка настроек](build/f8b/device-settings-final.txt), [разрешение тестового пакета](build/f8b/permission-final.txt), [установленная инструментальная сборка](build/f8b/joint-three-final/installed-packages.txt).

Ветка и HEAD совпадают с исходными, индекс пуст. Из исходных 27 файлов 24 совпали побайтово по SHA-256. Три описанных файла `androidTest` расширяют существующие проверки, в статусе добавился этот отчёт. `git diff --check` и `git diff --cached --check` — PASS. [Git после](build/f8b/git-status-after.txt), [SHA-256 после](build/f8b/worktree-sha256-after.txt), [сверка изменившихся путей](build/f8b/worktree-delta.txt).

Результат относится к физическому A55 с Android 17 / API 37. Другие версии Android, ручная приёмка TalkBack, GitHub Actions и полный набор из 487 Android-тестов имеют статус NOT RUN. Следующий полный прогон относится к отдельному этапу.
