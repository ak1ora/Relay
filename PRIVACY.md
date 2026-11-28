# Конфиденциальность в Relay

Relay — неофициальный клиент для Android, использующий Telegram API. Для входа и работы чатов приложение обращается к Telegram. Обработку номера телефона, данных аккаунта, сообщений и контактов со стороны Telegram описывает [политика конфиденциальности Telegram](https://telegram.org/privacy).

В публичной версии при входе можно выбрать прямое соединение или публичный MTProxy. Оператор выбранного прокси может видеть IP-адрес и время подключения. MTProto шифрует трафик Telegram между клиентом и серверами Telegram. Если соединение через публичный прокси задерживается, Relay может запросить новые адреса по HTTPS у открытого каталога. Каталог получает IP обычного HTTPS-запроса. Relay не передаёт ему номер телефона, данные аккаунта или содержимое чатов. [Документация MTProxy](https://core.telegram.org/proxy) · [Каталог MTProxy](https://iwizard7.github.io/MTProxy_list/)

Выбранный режим и адреса прокси хранятся на устройстве. Изменить выбор можно в настройках прокси до и после входа. Публичная сборка отключает резервное копирование приложения средствами Android и не запрашивает разрешения на чтение журнала звонков, номера телефона с SIM или отправку SMS. В сборке с Firebase сервис Google используется для доставки push-уведомлений. [Политика конфиденциальности Firebase](https://firebase.google.com/support/privacy)

Для сообщений об ошибках используйте Issues репозитория Relay. Не публикуйте там номер телефона, коды входа, данные сеансов или приватные ссылки на прокси.

## Privacy in Relay

Relay is an unofficial Android client that uses the Telegram API. Telegram handles account sign-in and messaging as described in the [Telegram Privacy Policy](https://telegram.org/privacy).

Users can choose a direct connection or a public MTProxy before signing in. A proxy operator can see your IP address and when you connect. MTProto encrypts Telegram traffic between the client and Telegram. If a public proxy connection is slow to start, Relay may fetch new addresses over HTTPS from a public catalog. The catalog receives the IP address for that HTTPS request. Relay sends it no phone number, account data, or chat content. [MTProxy documentation](https://core.telegram.org/proxy) · [Public MTProxy catalog](https://iwizard7.github.io/MTProxy_list/)

Relay stores the connection mode and proxy addresses on the device. You can change the mode before or after sign-in in Proxy Settings. The public build disables Android app backup and does not ask for call log, SIM phone number, or SMS sending permissions. Builds with Firebase use Google services to deliver push notifications. [Firebase privacy information](https://firebase.google.com/support/privacy)

Report issues in this repository. Keep phone numbers, login codes, session data, and private proxy links out of issue reports.
