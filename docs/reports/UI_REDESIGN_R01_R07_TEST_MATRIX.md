# Матрица тестирования R-01–R-07

## Четвёртый цикл приёмки R4

Результаты по SHA, сведения о сборках и доказательства публикуются в [отчёте R4](UI_REDESIGN_ROUND4_FINAL_REPORT.md). Объём ручной проверки описан в [чек-листе R4](UI_REDESIGN_ROUND4_MANUAL_ACCEPTANCE.md).

| Решение | Автоматическое покрытие |
|---|---|
| №87 | `CalendarDateWheelUiTest` выполняет последовательности касаний, проверяет дату, изоляцию родителя и поведение на границах. |
| №88 | `EditorScheduleIntegrationTest`, `R5aEditorUiTest`, `SubscriptionsUiTest`, `FinanceUiTest` и существующие доменные регрессии. Создание, повторное открытие, черновик, календарь, старая серия, ручная дата, прогноз и напоминания. |
| №89 | `R5aGalleryUiTest`, `R5aEditorUiTest`, `EditorUiTest`, `KeyboardRotationUiTest`, сценарии выхода при навигации по уведомлениям. Два пути Back, клавиатура, отказ, продолжение, темы и масштаб. |
| Обновление | Системный API 35 обновляет синтетическую `0.5-f04-test` до `0.6-f04-test`, проверяет один сертификат в паре, сохранение исходной установки, снимок Room 6, DataStore, изображение и ожидающее напоминание. Защищённое задание проверяется отдельно. |

Прежние проверки полей произвольного интервала для новой записи обновлены по №88. Поля и прежние ожидания расчёта перенесены в сценарии сохранённой серии. Селекторы действий выхода обновлены по №89. Проверки черновика и сохранённой записи при отказе сохранены.

## Третий цикл приёмки R3

Историческая контрольная точка остаётся в разделе R2. Ожидаемые сценарии R3 записаны в [TEST_PLAN](../../TEST_PLAN.md), фактические результаты — в [отчёте R3](UI_REDESIGN_ROUND3_FINAL_REPORT.md). Каждый прогон сверяется с его исходным SHA и XML. Расширенный API 31 входит в общий счёт с пересечением тестов.

| Решение | Автоматическое покрытие |
|---|---|
| №80 | `PaymentDateRangeTest`, `SubscriptionDomainTest`, `EditorFrequencyTest`, `EditorDraftRegressionTest`, `EditorScheduleIntegrationTest`, `CalendarDateWheelUiTest`, `R5aGalleryUiTest`. Календарные границы, опора, черновик, быстрые жесты, выбор и отмена календаря. |
| №80 · ручная дата | `ForecastEngineTest`, `NormalizedCostTest`, `FinanceIntegrationTest`, `ReminderRulesTest`, `SubscriptionsUiTest.manualPaymentTodayShowsNoProgressAndRequiresDateAfterPassing`. Единственное событие, отсутствие нормализации, прогресса и повтора, запрос уточнения после даты. |
| №81 и №83 | `R5aEditorUiTest.saveFollowsContentWithImeFontAndLandscape`, `EditorUiTest.discardingEditPreservesSavedNameAndAccountLabel`, `R5aGalleryUiTest`, навигационные проверки уведомлений и `UxOverlapF5Test`. Настоящая IME, прокрутка, единственное сохранение, Back, фиксация и отказ. |
| №84 | `MonthlyChartUiTest`, `FinanceStatisticsUiTest`, `LargeFontChartUiTest`, `FinanceNavigationTest`. Края, цели, шаг, быстрые нажатия, масштаб, сохранение выбора, системный шрифт и снимки. |
| №85 и №86 | `SubscriptionDomainTest`, `DetailsViewModelTest`, `LifecycleRepositoryTest`, `SubscriptionUseCasesTest`, `R5bLifecycleUiTest`, `R5bFontScaleUiTest`, `ReminderSystemRegressionTest`. Подтверждение и отказ, переход даты, исключение из прогноза и напоминаний, архив, восстановление, оформление и ID. |
| Схема и подпись | Room v5→v6, `f04_upgrade_data.py` и системный API 35. Две APK одного пакета, сертификат SHA-256, `install -r`, сохранение активной, отменённой и архивной записи, DataStore, изображения, ID и напоминания. Постоянный ключ проверяется отдельно. |

Причины адаптации прежних проверок:

- **№80.** Проверки общего компонента с историческим свободным диапазоном сохранены. Сценарии редактора используют ограниченное множество дат. У фикстур для редактирования короткого периода изменены дата действия или выбранный интервал, чтобы проверяемый список, восстановление опоры и пограничное значение оставались достижимыми. Прежняя дальняя дата задаётся старой сохранённой записью для проверки обратной совместимости.
- **№81.** `pinnedSaveStaysAvailableWithImeScrollFontAndLandscape` заменён проверкой `saveFollowsContentWithImeFontAndLandscape`. Тесты редактора, повторных сохранений и переходов из уведомлений прокручивают форму к Save перед нажатием. Проверки черновиков, блокировки операции, записи и навигации сохранены.
- **№83.** Галерея использует фактический диалог редактора, добавлены крупный шрифт и тёмная тема. Добавлена проверка сохранённых имени и подписи после отказа.
- **№84.** `arrowsShareOneCenteredCapsuleAndClampSelectionAtEitherEdge` заменён `separateArrowsAlignWithChartEdgesAndClampSelectionAtEitherEdge`. Сохранены утверждения о границах и выбранном месяце, добавлены позиции двух центров и сенсорные области.
- **№85–86.** Селекторы следуют новому пользовательскому тексту. Проверки ручных полей отмены заменены проверками вычисленной даты, возврата без подтверждения, изменения даты при открытой форме и идемпотентного перехода. Фикстуры отмены с будущим доступом используют дату не ранее завтра. Сценарий отмены в день платежа сверяет непосредственное попадание в архив.

## Второй цикл приёмки R2-01–R2-10

Ревизия `1362fe92a0bb37b9c11fbe8b5d60ebd8e2f61efe`. Debug и AndroidTest APK собраны. Lint в CI дал 0 ошибок и 30 предупреждений. Устаревшие тесты переключателя 3 / 6 / 12 и текстового диалога отмены заменены проверками согласованного поведения с реальными касаниями. Историческая матрица ниже сохранена. [CI №47691064003](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47691064003) · [Отчёт второго цикла](UI_REDESIGN_ROUND2_FINAL_REPORT.md) · [Чек-лист](UI_REDESIGN_ROUND2_MANUAL_ACCEPTANCE.md)

| Набор | PASS | FAIL | SKIP | NOT RUN |
|---|---:|---:|---:|---:|
| JVM | 449 | 0 | 0 | 0 |
| API 31, полный | 530 | 0 | 0 | 0 |
| API 31, расширенный целевой | 97 | 0 | 0 | 0 |
| API 33 | 62 | 0 | 0 | 0 |
| API 35, системный | 9 | 0 | 0 | 0 |

| Требования | Автоматическое покрытие второго цикла |
|---|---|
| R2-01, R2-05 | `CalendarDateWheelTest`, `CalendarDateWheelUiTest`, `R5aEditorUiTest`, `SubscriptionsUiTest`, `NotificationPublisherTest`. Формат, коррекция и границы, фиксирование, прерывание инерции, календарь и черновик |
| R2-02, R2-03, R2-10 | `RedesignPagerUiTest`, `RootChromeUiTest`, `NotificationNavigationUiTest`. Реальные последовательные касания без ожидания idle, переходы через всю панель, диагонали, последняя цель и скрытие на пустой статистике |
| R2-04 | `MonthlyChartUiTest`, `FinanceStatisticsUiTest`, `LargeFontChartUiTest`, `ForecastEngineTest`. Шесть из 12 месяцев, каждый шаг и границы, общий масштаб, смена года и месяца, сохранение выбора, ширина и хронология |
| R2-06 | `R5bLifecycleUiTest`, `DetailsOperationsIntegrationTest`, `LifecycleRepositoryTest`, `ReminderSystemRegressionTest`. Дата и отдельный экран, Back, пересоздание, защита от дубля, сохранение и напоминания |
| R2-07 | `TrackerFoundationTest` и `PeriodIndicatorUiTest`. Границы двух порогов и цветовой индикатор в обеих темах |
| R2-08, R2-09 | `SettingsRedesignUiTest`, `R4bGalleryUiTest`, проверка русских строк и `AGENTS.md`. Горизонтальные темы, крупный шрифт, переключатель и нейтральное обращение |


## Повторная регрессия D-01–D-25

Фактические результаты новой ревизии и привязка тестов к замечаниям ведутся в реестре повторной приёмки. Результаты прежнего SHA остаются историческими. [Реестр замечаний](UI_REDESIGN_R01_R07_ACCEPTANCE_CHANGES.md)

| Набор на `e48e82e` | PASS | FAIL | SKIP | NOT RUN | Проверенный результат |
|---|---:|---:|---:|---:|---|
| JVM | 444 | 0 | 0 | 0 | Gradle, Debug APK, инструментальная APK и Lint прошли. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47600600400/artifacts/15966439607) |
| API 31, полный | 518 | 0 | 0 | 0 | Завершены все инструментальные сценарии, включая прежние сбои. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47600600400/artifacts/15966439607) |
| API 31, целевой | 35 | 0 | 0 | 0 | Жесты барабанов, реальный шрифт 200%, ландшафт, диалог отмены с IME, холодные входы и гонки навигации. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47600600400/artifacts/15966692167) |
| API 33 | 62 | 0 | 0 | 0 | Навигация во время записи и при открытом календаре, системные разрешения, издатель и доставка. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47600600400/artifacts/15966418651) |
| API 35 | 9 | 0 | 0 | 0 | Установка и обновление с данными, холодный лаунчер и уведомление, выход из force-stop, reboot, Doze, часовой пояс, сдвиг часов. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47600600400/artifacts/15966512886) |

| Последний завершённый набор, `55ae148` | PASS | FAIL | SKIP | NOT RUN | Проверенный результат |
|---|---:|---:|---:|---:|---|
| JVM, локально | 444 | 0 | 0 | 0 | Debug и AndroidTest APK собраны. Lint 0 ошибок, 20 предупреждений. |
| API 31, целевой | 34 | 0 | 0 | 0 | Жесты, D-17, холодный вход из уведомления, гонки локатора, редактор, кнопки, реальные кадры. [Артефакт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47558151168/artifacts/15949156069) |
| API 31, полный CI | 0 | 0 | 0 | 518 | Основной job остановился на HTTP 429 KSP. [Job](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47558151168/job/145793073185) |
| API 33 | 61 | 1 | 0 | 0 | Оба системных разрешения прошли. Тайм-аут в единственном сценарии с сохранением. [Артефакт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47558151168/artifacts/15949675176) |
| API 35 | 1 | 8 | 0 | 0 | Два холодных запуска составляют один PASS. В восьми сценариях зафиксирован `KeyError` тестового JSON. [Артефакт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47558151168/artifacts/15948868286) |

На `8ebab53` добавлены явное удержание операции сохранения для сценария API 33, толерантный разбор отсутствующего `claim` в API 35 и проверка обеих колонок после прокрутки короткого диалога при системном шрифте 200%. Код и настройки приложения совпадают с `cc5afd9`. [Повторный прогон](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667)

| Набор на `8ebab53` | PASS | FAIL | SKIP | NOT RUN | Проверенный результат |
|---|---:|---:|---:|---:|---|
| JVM, GitHub | 444 | 0 | 0 | 0 | Точные числа из JUnit XML. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667/artifacts/15965279868) |
| API 31, полный | 517 | 1 | 0 | 0 | Все навигационные сценарии завершены. Один FAIL при открытой IME в ландшафте и шрифте 200%. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667/artifacts/15965279868) |
| API 31, целевой | 34 | 0 | 0 | 0 | При шрифте 200% в ландшафте обе цифры полностью видимы после прокрутки. Проверены действия выбора и отмена. [Отчёт и кадры](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667/artifacts/15965264453) |
| API 33 | 61 | 1 | 0 | 0 | Сценарий уведомления во время сохранения прошёл. Другой тест остановился на преждевременной проверке видимости календаря. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667/artifacts/15965891780) |
| API 35 | 6 | 3 | 0 | 0 | Холодный лаунчер, завершение Activity, настоящий reboot, Doze, смена пояса и системного времени прошли. Сбои обновления, перезапуска процесса и выхода из force-stop произошли при чтении тестовых данных. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47597406667/artifacts/15966161656) |

| Набор на `7cac2dc` | PASS | FAIL | SKIP | NOT RUN | Проверенный результат |
|---|---:|---:|---:|---:|---|
| JVM | 444 | 0 | 0 | 0 | KSP разрешён из восстановленного кэша. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47599511380/artifacts/15966825048) |
| API 31, полный | 0 | 0 | 0 | 518 | Основной job остановился до эмулятора, когда Maven Central вернул HTTP 429 в Lint. [Job](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47599511380/job/145924231115) |
| API 31, целевой | 35 | 0 | 0 | 0 | Подтверждены обе кнопки диалога при открытой IME в ландшафте и шрифте 200%. [Отчёт и кадры](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47599511380/artifacts/15966895899) |
| API 33 | 62 | 0 | 0 | 0 | В том числе уведомление во время записи, разбор открытого календаря и обе системные проверки разрешения. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47599511380/artifacts/15966074447) |
| API 35 | 0 | 9 | 0 | 0 | Системная модаль Pixel Launcher перекрыла окно приложения во всех девяти сценариях. Журнал `am_anr` идентифицирует пакет лаунчера. [Отчёт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47599511380/artifacts/15966851326) |

| Отложенный пункт | Техническая проверка | Физическая проверка |
|---|---|---|
| №17 | Compose: стрелки, границы окна, все периоды, выбор точной суммы, горизонтальный жест по диаграмме и диагональ | Ввод Galaxy A55 и плавность при быстрых повторах |
| №25 | Compose: фактическая дата, статус и период, измерение карточек в обычной и узкой компоновке, вычитка контраста | Bento на максимальном системном шрифте и в обеих темах |
| №41 | Compose semantics: роли, цели, значения и скрытая семантика. TalkBack отдельно | Системный фокус, порядок обхода, озвучивание и жесты службы |
| №43 | Узкая и широкая компоновка, ориентации и IME на эмуляторе при наличии | Планшетный размер и ландшафт с крупным шрифтом |
| №46 | Перепланирование, сохранение локального времени и дней, WorkManager и ledger. Reboot на доступном устройстве | Фактическое и запланированное время после перезагрузки |
| №47 | Смена разрешения, пояс, время, энергосбережение и Doze при доступности стенда | Ограничения фоновой работы One UI, повторное разрешение и один экземпляр события |
| D-24, D-25 | VectorDrawable и конфигурация ресурсов, сохранение режима `UiModeManager`, матрица старта 2 × 3, ошибка чтения | Маски лаунчера, холодный и тёплый Splash Screen, запуск из уведомления |
| D-18, D-19 | `SettingsReminderTimeUiTest` проверяет реальный drag, инерцию, прерывание, центрирование, циклы, независимость, восстановление черновика, Back, сохранение, ошибку и семантику. `ArchiveSettingsUiTest` проверяет реальную запись при пересоздании. `CrossScreenDesignUiTest` и `R4bGalleryUiTest` проверяют компоновки и сохраняют кадры | TalkBack как системная служба, тактильный отклик, плавность и крупный шрифт на Galaxy A55 |

Область — исходные проверки и новые критерии R-01–R-07 для Android-приложения. Предыдущий контрольный результат 429/429 JVM, 487/487 инструментальных тестов и успешный Lint приведён для сравнения. Покрытие по коду и факт исполнения проверок учитываются отдельно. [Контрольная точка](https://github.com/GlebSkorobogatov/subscriptions-android/commit/c8c4f7d16f8d867b7bed8dd9a7f3cdd9f2f123d9) · [Решения 1–30](UI_REDESIGN_R01_R07_SPEC.md) · [Ручная приёмка](UI_REDESIGN_R01_R07_MANUAL_ACCEPTANCE.md)

## Команды облачной проверки

JDK 21, Gradle Wrapper 8.13, Android SDK Platform 36 и Build Tools 35.0.0. Задачи записи и проверки запускаются из отдельного worktree. Команда инструментальной проверки применяется там, где `adb devices` показывает готовое тестовое устройство.

```sh
git diff --check
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:compileDebugAndroidTestKotlin --no-daemon --max-workers=2 --console=plain
./gradlew :app:connectedDebugAndroidTest --no-daemon --max-workers=2 --console=plain
./gradlew :app:assembleDebug -Pf04DeviceTest=true --no-daemon --max-workers=2 --console=plain
```

Отчёты JVM находятся в `app/build/test-results/testDebugUnitTest`, отчёты Lint — в `app/build/reports`, результаты Android-тестов — в `app/build/outputs/androidTest-results`. Для итоговых счётчиков суммируются атрибуты `tests`, `failures`, `errors`, `skipped` из JUnit XML. PASS = tests − failures − errors − skipped. При остановке до записи XML приводится последний опубликованный счётчик журнала. Компиляция Android-тестов фиксируется как отдельная проверка от запуска. [Инфраструктура CI](../../.github/workflows/android-integration.yml)

## Автоматическое и ручное покрытие

| Область | Проверки в репозитории или метод верификации | Ручные пункты |
|---|---|---|
| Настройка, добавление, редактор, несохранённый черновик | `SubscriptionsUiTest`, `EditorUiTest`, `R5aEditorUiTest`, `EditorDraftRegressionTest`, `EditorExitRequestTest` | 1, 13, 26, 42, 44 |
| Архивирование, восстановление, возобновление и удаление | `R5bLifecycleUiTest`, `DetailsOperationsIntegrationTest`, `LifecycleRepositoryTest`, `ArchiveSettingsUiTest` | 11, 23, 27–30 |
| Логотип и пользовательское изображение | `OfflineIconCatalogIntegrationTest`, `AssetStoreTest`, `SubscriptionCardModelTest` | 1, 19, 20, 24, 26 |
| Сохранение пользовательских данных | `TrackerDatabaseTest`, `StorageOpeningTest`, `StorageSafetyTest`, `SettingsIntegrationTest`, статическая сверка схем, манифеста и сборочных настроек | 44–45 |
| Резервное копирование | N/A по текущему контракту H | 48 |
| Островки, скрытие, устойчивость состояния | `RootChromeUiTest`, `RootNavigationUiTest`, `RootScrollPolicyTest`, `NavigationRestoreTest` | 2–9, 39, 41, 44, 49 |
| Свайпы, быстрая смена цели, диагонали, скролл графика | `RedesignPagerUiTest`, `FinanceNavigationTest`, `HorizontalChartBringIntoViewTest` | 4–9, 16–18 |
| Вложенные экраны, системный Back, уведомительный вход и гонки | `NavigationUiTest`, `NavigationRestoreTest`, `NotificationNavigationUiTest`, `NotificationNavigationRaceUiTest`, `DetailsOperationNavigationUiTest` | 9–13, 23, 26–27, 44 |
| Пустое состояние и первая подписка | `SubscriptionsRedesignUiTest`, `SubscriptionsUiTest`, проверка узкого окна и крупного текста | 12–13, 40, 42 |
| Прогноз, расчётная стоимость и долгие суммы | `ForecastEngineTest`, `NormalizedCostTest`, `ForecastRecoveryIntegrationTest`, `FinanceIntegrationTest`, `FinanceStatisticsUiTest` | 14–22, 40 |
| Столбцы, нули, выбор, период, рейтинг | `ChartHeightTest`, `MonthlyChartUiTest`, `LargeFontChartUiTest`, `RankingBarTest`, UI-тесты нового периода | 15–22, 39–40 |
| Разрешения, расписание, повторные доставки | `NotificationPermissionUiTest`, `NotificationPublisherTest`, `ReminderInfrastructureTest`, `ReminderWorkManagerTest`, `ReminderSystemRegressionTest` | 31–34, 46–47 |
| Светлая, тёмная и системная темы, анимации и параметры | `TrackerThemeTest`, `TrackerContrastTest`, `SettingsRedesignUiTest`, `SettingsIntegrationTest` | 35–39, 44 |
| Короткий экран, ландшафт, большой шрифт, планшет, IME | `CrossScreenDesignUiTest`, `LargeFontWindowUiTest`, `KeyboardRotationUiTest`, визуальная проверка устройства | 12, 18, 24–25, 35–43 |
| TalkBack, области нажатия, фокус и роль | `AccessibilityUiTest`, `RootChromeUiTest`, семантика графика. Полноценное чтение и системный фокус на устройстве | 3, 7, 18–21, 27, 41 |
| Плавность и стабильность композиций | Воспроизводимые сценарии по чек-листу, при наличии сравнение системных трасс на одном устройстве | 4–11, 16–18, 39, 49–50 |

## Реестр запусков

| Среда и ревизия | Проверка | Всего / PASS / FAIL / SKIP | Фактический результат |
|---|---|---|---|
| Контрольный SHA, исторические сведения | JVM | 429 / 429 / 0 / 0 | Исторические данные, вне результата редизайна |
| Контрольный SHA, исторические сведения | Instrumented | 487 / 487 / 0 / 0 | Исторические данные, вне результата редизайна |
| Codex Cloud, отдельный чистый `c8c4f7d` | JVM | 429 / 429 / 0 / 0 | PASS, 49 JUnit XML |
| Codex Cloud, отдельный чистый `c8c4f7d` | Lint | — | PASS, 0 ошибок, 8 предупреждений |
| Codex Cloud, отдельный чистый `c8c4f7d` | Debug и компиляция Android-тестов | — | PASS, собран `app-debug.apk` (35 359 638 байт), создан выход Kotlin компиляции Android-тестов |
| Codex Cloud, отдельный чистый `c8c4f7d` | Instrumented | — | NOT RUN |
| Codex Cloud, первый полный прогон рабочей ветки | JVM | 432 / 431 / 1 / 0 | FAIL, несинхронизированное завершение тестовых корутин из `HomeProjectionTest` выявилось в `SubscriptionsViewModelTest.overflowNeverProducesEmptyOrPartialTotals` |
| Codex Cloud, рабочая ветка, `bfa82ec` | JVM | 432 / 432 / 0 / 0 | PASS, 49 JUnit XML, 0 ошибок |
| Codex Cloud, рабочая ветка, `bfa82ec` | Lint | — | PASS, 0 ошибок, 2 исходных предупреждения (`ObsoleteSdkInt`, `UnusedResources`) |
| Codex Cloud, рабочая ветка, `bfa82ec` | Debug и компиляция Android-тестов | — | PASS для `:app:assembleDebug` и `:app:compileDebugAndroidTestKotlin` |
| Codex Cloud, рабочая ветка, `bfa82ec` | Изолированная APK | — | PASS, собрана с `-Pf04DeviceTest=true`, метаданные и подпись v2 сверены |
| Codex Cloud, рабочая ветка | Instrumented | — | NOT RUN, ADB без подключённых устройств, локальный эмулятор и KVM отсутствуют |
| Codex Cloud, отдельные R-01 / R-02 / R-03 | JVM, Lint и Debug | — | PASS для `8e3abbe`, `cfe1db0`, `a50a73d` 3 декабря 2026 года. Время Gradle 3:43, 2:09 и 3:20. |
| Codex Cloud, отдельные R-04 / R-05 / R-06 | JVM, Lint и Debug | — | PASS для `d0328e9`, `274de4c`, `461b0b5` 3 декабря 2026 года. Время Gradle 5:19, 3:43 и 4:15. |
| Codex Cloud, R-07 | JVM, Lint и Debug | 432 / 432 / 0 / 0 | PASS на `bfa82ec` после тестовой изоляции. |
| GitHub Actions, `f45111f`, 3 декабря 2026 | JVM | 432 / 432 / 0 / 0 | PASS |
| GitHub Actions, `f45111f` | Lint, Debug и компиляция Android-тестов | — | PASS |
| GitHub Actions, `f45111f`, эмулятор API 31 | Instrumented | 56 / 54 / 2 / 0 | FAIL. Падение во время очистки `ReminderWorkManagerTest`, 439 методов из инвентаря не завершились. |
| GitHub Actions, `f45111f` | Изолированная APK | — | SKIPPED после неполного инструментального запуска. |
| Codex Cloud, приложение после исправления подсказки | JVM, Lint, Debug, компиляция Android-тестов | 432 / 432 / 0 / 0 | PASS, Lint 0 ошибок и 2 предупреждения. |
| Codex Cloud, `e54c0c1` после правки фикстуры | Lint и компиляция Android-тестов | — | PASS, 35 задач, 11 выполнено, 24 актуальны. |
| GitHub Actions, `2f5bb70`, 3 декабря 2026 | JVM, Lint, Debug, компиляция Android-тестов | 432 / 432 / 0 / 0 | PASS. [Запуск №47072416235](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47072416235) |
| GitHub Actions, `2f5bb70`, эмулятор API 31 | Instrumented | 495 / 464 / 31 / 0 | FAIL, все сценарии отражены в XML. `ReminderWorkManagerTest` 15/15 PASS. [JUnit XML и 203 PNG](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47072416235/artifacts/15703723190) |
| GitHub Actions, `2f5bb70` | Изолированная APK | — | SKIPPED после падений Android-тестов. |
| Codex Cloud, `a8daed0` | JVM | 433 / 433 / 0 / 0 | PASS, 49 JUnit XML, 0 ошибок. |
| Codex Cloud, `a8daed0` | Lint, Debug и компиляция Android-тестов | — | PASS, Lint 0 ошибок и 2 исходных предупреждения. |
| Codex Cloud, `a8daed0` | Изолированная APK | — | PASS, проверены пакет, версия, SHA-256 и подпись v2. |
| GitHub Actions, `ce2bdc5`, 3 декабря 2026 | JVM, Lint, Debug, компиляция Android-тестов | 433 / 433 / 0 / 0 | PASS. [Запуск №47077179688](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47077179688) |
| GitHub Actions, `ce2bdc5`, эмулятор API 31 | Instrumented | 433 / 428 / 5 / 0 | TIMEOUT по 30-минутному пределу job. Последний счётчик журнала охватывает 433 из 495 тестов, 62 без итогового результата. В артефакте есть logcat, итоговый Android JUnit XML и PNG отсутствуют. [Артефакт](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47077179688/artifacts/15705923273) |
| GitHub Actions, `ce2bdc5` | Изолированная APK | — | SKIPPED после тайм-аута по прежнему порядку шагов. |
| GitHub Actions, `cb1cb35` | JVM, Lint, Debug и компиляция Android-тестов | 433 / 433 / 0 / 0 | PASS. [Запуск №47124417006](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47124417006) |
| GitHub Actions, `cb1cb35`, эмулятор API 31 | Instrumented | 495 / 491 / 4 / 0 | FAIL. Все сценарии завершены, четыре падения в `SettingsRedesignUiTest`. [JUnit XML и 232 PNG](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47124417006/artifacts/15733995921) |
| GitHub Actions, `cb1cb35` | Изолированная APK | — | PASS, подтверждены пакет `.f04test`, версия, подпись и SHA-256. [APK](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47124417006/artifacts/15731987364) |
| GitHub Actions, `1f2e3cc`, эмулятор API 31 | Instrumented | 495 / 494 / 1 / 0 | Четыре сценария настроек из прошлого прогона прошли, сбой в проверке черновика после пересоздания редактора. [Запуск №47182652742](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47182652742) · [JUnit XML и снимки](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47182652742/artifacts/15764972303) |
| GitHub Actions, `1f2e3cc` | JVM, Lint, Debug, компиляция Android-тестов и изолированная APK | 433 / 433 / 0 / 0 JVM | PASS. [APK](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47182652742/artifacts/15763872057) |
| GitHub Actions, `e5d6643`, эмулятор API 31, попытка 2 | Instrumented | 495 / 494 / 1 / 0 | Сценарий редактора прошёл. Ожидание `ActivityScenario` истекло в тесте уведомлений. JVM 433/433, Lint, Debug, компиляция и APK прошли. Попытка 1 остановилась до запуска тестов при загрузке KSP. [Запуск №47186490424](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47186490424) · [JUnit XML и снимки](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47186490424/artifacts/15767282223) |
| GitHub Actions, после синхронизации тестового жизненного цикла | Полный повтор | — | Актуальные результаты по HEAD и артефакты публикуются в проверках PR. [Проверки PR](https://github.com/GlebSkorobogatov/subscriptions-android/pull/18/checks) |
| Samsung Galaxy A55 / другие размеры окна | 50 ручных проверок | — | NOT RUN |
| Графические кадры `2f5bb70` | Скриншоты группы UI | — | 203 настоящих PNG в отчётах API 31, 17 просмотрены отдельно. [JUnit XML и 203 PNG](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47072416235/artifacts/15703723190) |
| TalkBack и профилирование | Системный фокус, прокрутка, переходы | — | NOT RUN |

Запуск контрольного SHA на JDK 21.0.9 завершился `BUILD SUCCESSFUL in 6m 31s`, 61 выполненная задача. Предварительные попытки упирались в служебный каталог ADB, ограничение FileLockContentionHandler в песочнице и отсутствие Espresso 3.7.0 в offline-кэше. Успешный запуск контрольной точки использовал управляемое облачное окружение с разрешённым доступом к зависимостям. В промежуточной сборке рабочей копии компилятор остановился на строковом ресурсе, пока шли параллельные правки. Ресурс добавлен. Финальный прогон `bfa82ec` завершился `BUILD SUCCESSFUL in 2m 12s`. Из 61 задачи выполнено 27, ещё 34 использовали актуальные выходные данные. Первый отдельный запуск R-05 оборвался из-за завершения daemon Gradle. Повтор R-05 завершился успешно. Прогон `a8daed0` завершился `BUILD SUCCESSFUL in 2m 42s`, 25 задач выполнены и 36 использовали актуальные выходные данные.

## Изменённые и новые регрессионные проверки

Добавлено 8 инструментальных методов и 4 JVM-метода, включая проверку фильтра вертикального ввода после второго CI. Статический инвентарь инструментальных тестов содержит 495 методов с `@Test` против 487 в контрольной точке. Количество исполненных методов приводится по итоговым XML.

| Проверка | Характер изменения | Гарантия |
|---|---|---|
| `RootScrollPolicyTest` | Добавлены тесты промежуточного положения, немедленного разворота и сохранённой экспозиции после первого измерения. Пересмотрены размеры, контраст и непрозрачность. | Панели следуют за вертикальным входом, не реагируют на горизонтальную ось, имеют контраст и остаются доступны. |
| `RootChromeUiTest`, `DesignSystemUiTest` | Обновлены прежние размеры 204 × 60 dp и альфа 0,85 под новое решение. | Компактная центрированная капсула 256 × 58 dp, контраст, непрозрачность и отсутствие перехвата вне островка. |
| `NavigationUiTest`, `RootNavigationUiTest` | Обновлены ожидания для заголовка финансов и отбора активного корня. | Переключение, выбор и возврат остаются проверяемыми. |
| `SubscriptionsRedesignUiTest` | Ожидания пустого состояния приведены к Canvas-иллюстрации и новому тексту. | Пустое состояние удерживает кнопку добавления и доступность в коротком окне. |
| `RedesignPagerUiTest` | Добавлены сценарии движения/разворота индикатора до отпускания, быстрых переключений, защиты вложенного редактора, обоих краёв графика и диагонального жеста с восстановлением. В `b1b30b6` добавлено начало свайпа из области подсказки. В `edad16c` положение списка фиксируется после реального жеста. | Проверяются устойчивость, выбор вкладки, точное смещение и скрытие обоих островков после пересоздания Activity. |
| `RedesignPagerStateUiTest` | Добавлено сохранение состояния во время удерживаемого свайпа и новый свайп после восстановления. | Восстанавливается подтверждённая вкладка, движение нового жеста остаётся доступным. |
| `AccessibilityUiTest`, `R5aEditorUiTest`, `SyntheticPickerImage.kt` | Уточнено ожидание фактического появления либо закрытия листов и клавиатуры. DocumentsUI ищет точное имя синтетического изображения. | Сохранены утверждения о доступности кнопки над IME, изменении периода и выборе изображения. |
| `SettingsRedesignUiTest`, `RootChromeUiTest`, `FinanceTouchTargets.kt` | Жесты и проверки нацелены на реально видимые области и учитывают системный масштаб. | Проверяются достижимость элемента, отсутствие перекрытия и мгновенное скрытие при нулевом системном масштабе. |
| `DetailsUiTest` | Добавлена проверка быстрого повторного касания и закрытия нижнего меню первым Back. | Карточка открывает один экран, меню доступно и закрывается раньше выхода из деталей. |
| `FinanceNavigationTest`, `MonthlyChartUiTest`, `FinanceUiTest`, `FinanceStatisticsUiTest` | Прежний запрет переключателей заменён новой проверкой 3 / 6 / 12 месяцев и точных значений. Добавлена быстрая смена горизонта. В `fcabc22` переходы внутри тестов навигации используют стабильные ключи разделов, а пересоздание и восстановление отмечаются в logcat. | Проверяются ожидаемые события, доступные периоды, выбранный месяц, сохранение выбора после пересоздания, реальное касание «За год» и доступность полной суммы. |
| `HomeProjectionTest` | Завершение тестовых корутин синхронизировано с восстановлением Dispatchers.Main. | Сохранены сценарии и утверждения исходного теста. |
| `ReminderWorkManagerTest` | В `e54c0c1` изолированный стенд ждёт окончания работ, отмены области корутин и завершения обратных вызовов перед закрытием базы. | Сами сценарии напоминаний сохранены, ожидание проводит штатное завершение тестового планировщика. |
| `UxOverlapF5Test` | Координатный тап по «За год» и пересоздание адаптированы к новому порогу жеста и восстановлению скрытого состояния. | Проверяются неперекрытая цель, фактическое нажатие и сохранение YEAR. |
| `RankingBarTest` | Замена шкалы относительно максимума на долю от суммы. Сохранены сценарии округления и больших рациональных значений. Добавлен случай одной записи. | Точная доля, одинаковый период числителя и знаменателя, отсутствие неопределённого значения в UI при нулевой сумме. |
| `SettingsNotificationRedesignUiTest` | Добавлена проверка отображения реального состояния разрешений и делегирования перехода в настройки. | Кнопка вызывает существующий сценарий, карточка отражает фактический статус. |
| `SettingsTestNavigation.kt`, `KeyboardRotationUiTest`, `R4bGalleryUiTest` | Перед касанием строки напоминаний helper измеряет положение, прокручивает её в доступную область и ждёт видимого диалога. Коммит `edad16c`. | Реальное касание запускает диалог. Проверки выбора дней, клавиатуры и восстановления сохранены. |
| `SettingsTestNavigation.kt`, `SettingsRedesignUiTest` | В `1b71637` добавлены измерение свободной зоны перед касанием архива и системных настроек, проверка восстановления до изменения позиции тестом и измерение абсолютной разницы соответствующих пикселей. | Сохранены вызовы реальных жестов и проверка конечных назначений. Проверяются точная позиция, значение переключателя, мгновенное исчезновение семантики островков, их геометрия и остаток движения между кадрами. |
| `R5aEditorUiTest.backClosesTheSheetBeforeTheDraftAndRecreationKeepsIt` | Перед вводом в поле опорного дня тест касанием переводит фокус, ждёт IME и проверяет значение до пересоздания. | Ввод остаётся в интерфейсе. Сравнение точного значения после пересоздания и проверки поэтапного Back сохранены. |
| `DetailsOperationNavigationUiTest`, `ActivityScenarioIntentSync.kt` | Сценарий уведомления во время удаления вызывает реальное пересоздание и ждёт `RESUMED` нового экземпляра через Lifecycle Monitor. Возврат проверяется системной кнопкой Back. | Тест подтверждает новый экземпляр Activity, заблокированный диалог, ожидание завершения удаления, маршрут уведомления, удаление записи и возврат в список. |

## CI и артефакты

Для пары веток `codex/ui-redesign-r01-r07 → codex/post-regression-baseline` из того же репозитория используется workflow `Android integration API 31`. Первый запуск оборвался при очистке WorkManager. Третий дошёл до финансового теста создания подписки и перестал продвигаться после пересоздания Activity. Предшествующий тест выбранного последнего месяца завершился после смены темы и поворота. [Запуск №47033614995](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47033614995) · [Запуск №47077179688](https://github.com/GlebSkorobogatov/subscriptions-android/actions/runs/47077179688)

С `b877c66` workflow собирает `.f04test`, проверяет идентификатор пакета и подпись, сохраняет SHA-256 и публикует артефакт после JVM, сборки, Lint и компиляции Android-тестов. Затем запускается полный набор Android-тестов с 90-секундным пределом на тест для PR редизайна. API 31 покрывает минимальную версию приложения. Системные анимации на эмуляторе отключены. Пружинные переходы с включённым системным масштабом, разрешения Android 17 и TalkBack требуют отдельной проверки. [CI](../../.github/workflows/android-integration.yml) · [Итоговый отчёт](UI_REDESIGN_R01_R07_FINAL_REPORT.md)

Задание `notifications-api33` включается только для пар F-03 → F-02, F-04 → F-03 и G-03 → G-02. Задание `reminders-system-api35` включается только для F-04 → F-03. В PR №18 оба задания пропущены по конфигурации, результаты для этих API отсутствуют. [Workflow](../../.github/workflows/android-integration.yml)
