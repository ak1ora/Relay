# Relay для Android

Relay — неофициальный клиент на базе [Telegram для Android](https://github.com/TelegramMessenger/Telegram-Android). Основа сборки — ревизия `21f7d109da6ab3506c9e9577f98c6a38771ab335` и зафиксированные в ней подмодули. Пакет `dev.relay.android` устанавливается рядом с официальным приложением. Лицензия исходников указана в [LICENSE](LICENSE).

## Прокси

Личная сборка включает MTProxy на чистой установке. В публичной сборке каждая новая установка предлагает выбрать способ подключения перед входом. Щит на экране входа открывает настройки прокси.

- **Публичный MTProxy** включает автоматический режим. При потере связи клиент последовательно проверяет сохранённые и встроенные адреса. Когда они исчерпаны, он загружает до пяти новых кандидатов из [открытого каталога](https://iwizard7.github.io/MTProxy_list/best.txt) и проверяет их через MTProto. Рабочие адреса сохраняются локально.
- **Повторить подключение** запускает проверку сохранённых адресов сразу. Запросы к HTTPS-каталогу идут с интервалом минимум пять минут.
- **Вставить ссылку MTProxy** позволяет добавить свой прокси. Выбор отдельного прокси переводит клиент в ручной режим. Для прямого подключения выключи **Использовать прокси**. Выбор сохраняется после перезапуска.

Автоматический режим проверяет публичные IPv4-адреса из каталога. Ручной импорт поддерживает штатные ссылки MTProxy с IP или доменом. Оператор публичного прокси видит IP подключения. [Документация MTProxy](https://core.telegram.org/proxy)

## Сборка личного APK

Потребуются JDK 17, Android SDK 36, Build Tools 36.0.0, NDK `27.2.12479018` и CMake `3.22.1`. Для свежего клона установи Git LFS и загрузи подмодули с помощью `git submodule update --init --recursive --depth=1`.

1. Создай приложение в [Telegram API development tools](https://my.telegram.org/apps) и заполни `telegram.apiId` и `telegram.apiHash` в локальном файле `relay.local.properties`. Шаблон — `relay.local.properties.example`.
2. Для сборки с Firebase добавь `google-services.json` для `dev.relay.android` в `TMessagesProj_AppStandalone/src/afat/`. Эта конфигурация используется для фоновых FCM-уведомлений.
3. Выполни `Tools/build-relay.sh -PrelayAbi=arm64-v8a` для ARM64 или `Tools/build-relay.sh` для универсального APK.

Скрипт создаёт локальный ключ подписи при первом запуске. Сохрани папку `.relay-signing` для установки обновлений поверх предыдущей версии. APK появится в `TMessagesProj_AppStandalone/build/outputs/apk/afat/standalone/app.apk`.

Флаг `-PrelaySmoke` собирает тестовый APK с демонстрационным API ID Telegram для проверки запуска и прокси. Для рабочего входа собери APK с собственными реквизитами. [Документация Telegram API](https://core.telegram.org/api/obtaining_api_id)

## Проверки

`Tools/relay-tests/run.sh` проверяет формат каталога, дубликаты, порты, секреты и исключение непубличных адресов. Для проверки на Android установи чистую сборку и проверь щит на экране входа, автоматический переход на резервный MTProxy, сохранение ручных настроек после перезапуска и доставку сообщения и фото через активный прокси.

## GitHub Releases

Публичная версия предназначена для Android 6.0 и новее. Релизный APK содержит ARM64, ARMv7, x86 и x86-64. На первом экране пользователь выбирает прямое соединение или публичный MTProxy. Сведения о прокси и данных собраны в [политике конфиденциальности Relay](PRIVACY.md).

1. Перед первым выпуском проверь вход с собственным Telegram API ID, получение и отправку сообщений и фото, а также фоновые уведомления на сборке с подключённым Firebase. Пройди эти сценарии на тестовом устройстве до публикации.
2. Используй один и тот же ключ из `.relay-signing` для всех публичных APK. Храни его резервную копию отдельно от Git. Для обновлений увеличивай `RELAY_VERSION_CODE` и обновляй `RELAY_VERSION_NAME` в `gradle.properties`.
3. Из чистого коммита выполни `Tools/package-relay-release.sh`. Скрипт требует собственные реквизиты Telegram, собирает и проверяет подписанный APK для всех четырёх архитектур и сохраняет его вместе с `SHA256SUMS` и `SOURCE.txt` в `release/Relay-<версия>/`.
4. Опубликуй ветку `relay-public` в отдельном публичном форке Telegram для Android. В нём уже есть базовый коммит Telegram. Для нового репозитория без истории форка сначала загрузи полную историю командой `git fetch --unshallow origin`, если `git rev-parse --is-shallow-repository` возвращает `true`. В репозитории Relay создай GitHub Release по тегу `v<версия>` на коммите из `SOURCE.txt`. Прикрепи три файла из указанной папки и добавь ссылку на [политику конфиденциальности](PRIVACY.md). Исходники точной версии можно получить из тега через `git clone --recurse-submodules --branch v<версия> <URL-репозитория>`. [GitHub Releases](https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases)

Описание релиза для пользователей:

> Relay — неофициальный клиент для Android, который использует Telegram API. Приложение устанавливается рядом с официальным Telegram. При первом входе можно выбрать прямое подключение или встроенный публичный MTProxy.
>
> Relay is an unofficial Android client using the Telegram API. It installs alongside the official Telegram app and lets you choose a direct connection or built-in public MTProxy at sign-in.
