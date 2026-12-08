# Локальная подпись APK «Подписки»

R5 использует `f04Owner`, пакет `com.glebskorobogatov.subscriptiontracker.f04test`, версию `0.7-f04-test` и `versionCode 7`. Вариант наследует оптимизацию Release, удаление неиспользуемых ресурсов и конфигурацию без отладки. Обычный Release сохраняет отдельный `applicationId` без `.f04test`. Результаты проверок и точный SHA кандидата приведены в [отчёте R5](RELEASE_OPTIMIZATION_REPORT.md).

CI собирает unsigned APK и временно подписывает её для проверки с синтетическими данными. У этих двух артефактов и APK, которую владелец подпишет на своём компьютере, разные назначения. APK с постоянной подписью проходит отдельную проверку обновления и приёмку на Galaxy A55 перед вводом реальных данных.

## Сборка и подпись в Android Studio

1. Получите `main` из GitHub. Для новой копии используйте `git clone --branch main https://github.com/GlebSkorobogatov/subscriptions-android.git`. Для существующего проекта сохраните локальные изменения, выполните команды ниже и откройте эту же папку в Android Studio. `--ff-only` сохраняет независимую локальную историю, если ветки разошлись. SHA слитой ревизии указан в PR интеграции, ссылка на него приведена в документе передачи. [Ветка main](https://github.com/GlebSkorobogatov/subscriptions-android/tree/main) · [Передача работы](CODEX_HANDOFF.md)

   ```sh
   git status --short
   git fetch origin refs/heads/main:refs/remotes/origin/main
   git switch main
   git merge --ff-only origin/main
   git rev-parse HEAD
   ```

2. В Android Studio с поддержкой AGP 8.11.1 откройте корень проекта с `settings.gradle.kts`. Установите JDK 21, выберите его как Gradle JDK в настройках Gradle. Через SDK Manager установите Android SDK Platform 36, Build Tools 35.0.0 для проверки подписи, Platform Tools и компоненты, которые потребует Gradle Sync.
3. Добавьте `f04DeviceTest=true` в локальную копию корневого файла `gradle.properties` и запустите **File → Sync Project with Gradle Files**. В **View → Tool Windows → Build Variants** у модуля `app` должен появиться `f04Owner`. Для CLI используйте `-Pf04DeviceTest=true`. Изменение `gradle.properties` для Studio остаётся локальным.
4. Выберите **Build → Generate Signed App Bundle or APK → APK → app**. Нажмите **Create new…**. Сохраните keystore вне Git, например в защищённом каталоге на локальном диске. Задайте alias `subscriptions-f04test`, срок действия не менее 25 лет, надёжные пароли и нейтральное имя сертификата. Имя сертификата видно в APK. Для следующих выпусков используйте **Choose existing…** и тот же alias. Храните пароли в менеджере паролей.
5. В мастере подписи выберите именно `f04Owner` и папку результата. Если мастер предлагает схемы подписи, включите V2 и V3, когда они доступны. Затем проверьте итоговый файл командами ниже. Локальная сборка использует Gradle и локальный keystore и не требует секретов GitHub Actions.

   ```sh
   APK=/path/to/signed-f04Owner.apk
   TOOLS="$ANDROID_HOME/build-tools/35.0.0"
   "$TOOLS/apksigner" verify --verbose --print-certs "$APK"
   "$TOOLS/aapt" dump badging "$APK"
   "$TOOLS/aapt" dump xmltree "$APK" AndroidManifest.xml
   ```

   Ожидается один подписант. Для проверки обеих включённых схем V2 и V3 повторите `apksigner verify` с `--min-sdk-version 24`. Запишите `Signer #1 certificate SHA-256 digest` и сравнивайте его при каждом выпуске. Для R5 `aapt` должен показать `.f04test`, `versionCode='7'`, `versionName='0.7-f04-test'`. Проверьте отсутствие `application-debuggable`, `ReminderSystemProbeReceiver` и `IsolatedMainActivity`. Сохраните APK, контрольную сумму SHA-256 и каталог `app/build/outputs/mapping/f04Owner/` с этой сборки. Retrace использует `mapping.txt` именно от APK, на которой произошло падение.
6. До первой установки с реальными данными проверьте совместимое обновление на синтетических данных по сценарию ниже. Подключите Galaxy A55 с разрешённым ADB и установите подписанную APK командой `adb install -r "$APK"`. При первой установке пакет может отсутствовать. При другой подписи Android отклоняет обновление. Если сертификат установленного пакета неизвестен, получите путь к base APK командой `adb shell pm path com.glebskorobogatov.subscriptiontracker.f04test`, скопируйте APK через `adb pull` и проверьте отпечаток через `apksigner verify --print-certs`. Если на A55 осталась APK со старым тестовым ключом, сначала проверьте, что в ней только синтетические данные. Для реальных данных остановитесь и сохраните действующую установку. Удаление приложения стирает его хранилище.

Для Windows используйте `gradlew.bat` и программы из `%ANDROID_HOME%\build-tools\35.0.0`, включая `apksigner.bat` и `aapt.exe`. [Подпись приложения в Android Studio](https://developer.android.com/studio/publish/app-signing) · [apksigner](https://developer.android.com/tools/apksigner) · [Retrace](https://developer.android.com/tools/retrace)

## Та же сборка через Gradle и apksigner

Выполните из корня проверенной ревизии. Команды предполагают штатную упаковку AGP и отдельные входной и выходной файлы. Если `zipalign -c` обнаружит нарушение выравнивания, выполните `zipalign -P 16 -v 4 INPUT.apk ALIGNED.apk` и передайте выровненный файл в `apksigner`.

```sh
./gradlew :app:assembleF04Owner -Pf04DeviceTest=true
TOOLS="$ANDROID_HOME/build-tools/35.0.0"
UNSIGNED=app/build/outputs/apk/f04Owner/app-f04Owner-unsigned.apk
"$TOOLS/zipalign" -c -P 16 -v 4 "$UNSIGNED"
"$TOOLS/apksigner" sign --ks /path/outside/git/subscriptions-f04test.jks \
  --ks-key-alias subscriptions-f04test --v1-signing-enabled false \
  --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
  --out /path/outside/git/subscriptions-0.7-f04-test.apk "$UNSIGNED"
```

Введите пароли в запросе `apksigner`. Перед установкой проверьте сертификат и метаданные командами выше. Файл keystore, его пароль и пароль ключа остаются на доверенном компьютере и в его защищённых копиях. [zipalign](https://developer.android.com/tools/zipalign)

## Совместимое обновление с постоянным ключом

1. В отдельной рабочей копии Git извлеките точную базу R4 `dbad242bd0b7e2b9c761d5664ce8d4256090600e`. Включите `f04DeviceTest` и соберите `f04Owner` из неё. Получится неоптимизированная неотладочная APK `0.6-f04-test` / `6`. Соберите оптимизированный `f04Owner` с интегрированной ревизии `main`, указанной в PR интеграции. Подпишите обе APK одним локальным ключом через Studio или `apksigner`, сохранив их под разными именами.
2. Сверьте один `applicationId`, одинаковые SHA-256 сертификатов и увеличение `versionCode` с 6 до 7. Сначала установите 6 на чистый тестовый эмулятор или отдельное устройство без реальных данных. На Galaxy A55 используйте этот сценарий, если `.f04test` отсутствует во всех профилях или установлен с тем же постоянным сертификатом и содержит только синтетические данные. Android применяет сертификат пакета для всех профилей устройства. Создайте несколько синтетических подписок, включая активную с фото, отменённую с будущим концом доступа, архивную и подписку с ручной датой. Настройте тему и ближайшее фоновое напоминание. Зафиксируйте названия, статусы, даты, изображение и настройки. Для проверки конкретных исторических периодов и UUID используйте доказательства отдельного синтетического теста API 35 из отчёта R5.
3. Установите `adb install -r /path/to/subscriptions-0.7-f04-test.apk` поверх 6. Проверьте, что команда завершилась `Success`, а `adb shell dumpsys package com.glebskorobogatov.subscriptiontracker.f04test` показывает `versionCode=7` и прежнее `firstInstallTime`. Проверьте созданные записи, фото, настройки и доставку напоминания. Откройте приложение из уведомления, перезагрузите устройство и повторите запуск. Запишите результаты на A55 и SHA-256 сертификата.
4. Для следующих обновлений сохраните идентификатор `.f04test`, используйте тот же сертификат и увеличьте `versionCode`. Повторяйте проверку на синтетической копии с последнего принятого выпуска перед установкой обновления на устройство с реальными данными.

## Резервирование ключа

Сохраните две зашифрованные резервные копии keystore в независимых местах. Например, одну на отключаемом зашифрованном носителе, другую в отдельном защищённом хранилище. Пароли и alias сохраните в менеджере паролей отдельно от файлов. Откройте каждую копию на доверенном компьютере и сравните SHA-256 сертификата с оригиналом через `keytool -list -v -keystore /path/to/copy.jks -alias subscriptions-f04test`. Храните публичный отпечаток вместе с метаданными APK. Новый сертификат не сможет обновить установку со старым сертификатом. Резервирование ключа сохраняет возможность подписывать обновления. Хранилище подписок остаётся локальным, Android Auto Backup и D2D выключены.

## Необязательная защищённая подпись в GitHub

Существующий `f04test-permanent-signing` остаётся отдельной возможностью для отдельно согласованного ключа. Для локального ключа владельца используйте процесс выше, сохраняя приватный ключ вне GitHub, Codex и чатов. Настройки исторического задания зафиксированы в [инструкции R4](https://github.com/GlebSkorobogatov/subscriptions-android/blob/dbad242bd0b7e2b9c761d5664ce8d4256090600e/docs/reports/APK_SIGNING.md). Workflow R5 привязывает защищённое задание к PR №18 и запускает его после штатной регрессии и проверки временной оптимизированной APK. Для сборки из `main` используется локальная инструкция выше. Оно использует `f04test-signing`, `F04_SIGNING_ENABLED` и закреплённый публичный SHA-256. Задание проверяет обновление двух неотладочных APK 6 → 7 на синтетических данных и публикует `subscriptions-r5-owner-acceptance-permanent` только после успешных проверок. Этот результат относится к сертификату, реально доступному заданию. [GitHub Environments](https://docs.github.com/actions/deployment/targeting-different-environments/managing-environments-for-deployment)
