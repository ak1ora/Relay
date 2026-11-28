# Relay для Android

Relay — неофициальный клиент на базе [Telegram для Android](https://github.com/TelegramMessenger/Telegram-Android). Основа сборки — ревизия `21f7d109da6ab3506c9e9577f98c6a38771ab335` и зафиксированные в ней подмодули. Пакет `dev.relay.android` устанавливается рядом с официальным приложением. Лицензия исходников указана в [LICENSE](LICENSE).

## Прокси

Личная сборка включает локальный MTProxy на чистой установке. В публичной сборке перед входом можно выбрать способ подключения. Щит на экране входа открывает настройки прокси.

- **Локальный MTProxy** запускает прокси внутри Relay на `127.0.0.1`. Прокси подключается к дата-центрам Telegram по защищённому WebSocket и пробует прямое TCP-соединение с Telegram при недоступности WebSocket. При обновлении прежний автоматический режим переключается на локальный прокси.
- **Перезапустить локальный прокси** заново запускает прокси и переподключает клиент.
- **Вставить ссылку MTProxy** позволяет добавить свой прокси. Выбор отдельного прокси переводит клиент в ручной режим. Для прямого подключения выключи **Использовать прокси**. Выбор сохраняется после перезапуска.

Встроено ядро [Flowseal/tg-ws-proxy v1.12.0](https://github.com/Flowseal/tg-ws-proxy/tree/3fc8b9ee984fc36f52d59b2323735dc8d681864d) с настройками для Android. Копия [лицензии MIT](TMessagesProj/src/main/assets/licenses/tg-ws-proxy.txt) включена в APK.

## Сборка личного APK

Потребуются JDK 17, `python3.10` в `PATH`, Android SDK 36, Build Tools 36.0.0, NDK `27.2.12479018` и CMake `3.22.1`. Для свежего клона установи Git LFS и загрузи подмодули с помощью `git submodule update --init --recursive --depth=1`.

1. Создай приложение в [Telegram API development tools](https://my.telegram.org/apps) и заполни `telegram.apiId` и `telegram.apiHash` в локальном файле `relay.local.properties`. Шаблон — `relay.local.properties.example`.
2. Для сборки с Firebase добавь `google-services.json` для `dev.relay.android` в `TMessagesProj_AppStandalone/src/afat/`. Эта конфигурация используется для фоновых FCM-уведомлений.
3. Выполни `Tools/build-relay.sh -PrelayAbi=arm64-v8a` для ARM64 или `Tools/build-relay.sh` для универсального APK.

Скрипт создаёт локальный ключ подписи при первом запуске. Сохрани папку `.relay-signing` для установки обновлений поверх предыдущей версии. APK появится в `TMessagesProj_AppStandalone/build/outputs/apk/afat/standalone/app.apk`.

Флаг `-PrelaySmoke` собирает тестовый APK с демонстрационным API ID Telegram для проверки запуска и прокси. Для рабочего входа собери APK с собственными реквизитами. [Документация Telegram API](https://core.telegram.org/api/obtaining_api_id)

## Проверки

`Tools/relay-tests/run.sh` проверяет запуск и остановку локального прокси и двустороннюю передачу зашифрованного пакета через тестовый WebSocket. Для запуска проверки нужны пакеты Python `certifi`, `httpx[http2]` и `cryptography`. На Android проверь выбор режима на экране входа, переключение на прямое подключение, сохранение выбора после перезапуска, доставку сообщений и фото.

## GitHub Releases

Публичная версия предназначена для Android 7.0 и новее. Релизный APK содержит ARM64, ARMv7, x86 и x86-64. На первом экране пользователь выбирает прямое соединение или локальный MTProxy. Сведения о прокси и данных собраны в [политике конфиденциальности Relay](PRIVACY.md).

1. Перед первым выпуском проверь вход с собственным Telegram API ID, получение и отправку сообщений и фото, а также фоновые уведомления на сборке с подключённым Firebase. Пройди эти сценарии на тестовом устройстве до публикации.
2. Используй один и тот же ключ из `.relay-signing` для всех публичных APK. Храни его резервную копию отдельно от Git. Для обновлений увеличивай `RELAY_VERSION_CODE` и обновляй `RELAY_VERSION_NAME` в `gradle.properties`.
3. Из чистого коммита выполни `Tools/package-relay-release.sh`. Скрипт требует собственные реквизиты Telegram, собирает и проверяет подписанный APK для всех четырёх архитектур и сохраняет его вместе с `SHA256SUMS` и `SOURCE.txt` в `release/Relay-<версия>/`.
4. Опубликуй ветку `relay-public` в отдельном публичном форке Telegram для Android. В нём уже есть базовый коммит Telegram. Для нового репозитория без истории форка сначала загрузи полную историю командой `git fetch --unshallow origin`, если `git rev-parse --is-shallow-repository` возвращает `true`. В репозитории Relay создай GitHub Release по тегу `v<версия>` на коммите из `SOURCE.txt`. Прикрепи три файла из указанной папки и добавь ссылку на [политику конфиденциальности](PRIVACY.md). Исходники точной версии можно получить из тега через `git clone --recurse-submodules --branch v<версия> <URL-репозитория>`. [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)

Описание релиза для пользователей:

> Relay — неофициальный клиент для Android, который использует Telegram API. Приложение устанавливается рядом с официальным Telegram. При первом входе можно выбрать прямое подключение или локальный MTProxy.
>
> Relay is an unofficial Android client using the Telegram API. It installs alongside the official Telegram app and lets you choose a direct connection or the built-in local MTProxy at sign-in.
