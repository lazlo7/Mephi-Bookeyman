# Mephi-Bookeyman

Бронирование гостиничных номеров с ручным выбором или автоподбором по загрузке на java 21.

## Запуск и тесты

Из корня проекта выполните сборку с тестами создайте ключ и запустите Eureka.

```bash
./gradlew clean build
(umask 077 && openssl rand -base64 32 > .gradle/jwt-secret)
./gradlew :eureka-server:bootRun
```

Запустите каждую команду в отдельном термнале из той же папки.

```bash
JWT_SECRET=$(cat .gradle/jwt-secret) ./gradlew :booking-service:bootRun --args='--spring.profiles.active=demo'
JWT_SECRET=$(cat .gradle/jwt-secret) ./gradlew :hotel-service:bootRun --args='--spring.profiles.active=demo'
JWT_SECRET=$(cat .gradle/jwt-secret) ./gradlew :api-gateway:bootRun
```

Дождитесь статуса `UP` у трех сервисов в [Eureka](http://localhost:8761).
Потом запустите `./gradlew :api-gateway:demoTest` для проверки бронирлования и отмены.

## API

Шлюз - `http://localhost:8080`. 
Логин - `POST /api/users/auth` с телом `{"username":"user","password":"demo-user"}`.
Передавайте полученный токен в хедере `Authorization: Bearer <token>`.
Демо администратор - `admin` / `demo-admin`.

- [Booking Swagger UI](http://localhost:8081/swagger-ui.html) - `/api/users` и `/api/bookings` через шлюз
- [Hotel Swagger UI](http://localhost:8082/swagger-ui.html) - `/api/hotels` и `/api/rooms` через шлюз.

Для автоподбора отправьте `POST /api/bookings` с полями `autoSelect: true`, `startDate`
и `endDate` в формате `YYYY-MM-DD`. При повторе запроса используйте тот же `X-Request-Id`.

## Архитектура и решения (ADR)

```text
Клиент -> Gateway:8080 -> Booking:8081 -> H2 (users, bookings)
             |                 |
             +------------> Hotel:8082 -> H2 (hotels, rooms, room_reservations)
```

- Gateway, Booking и Hotel проверяют jwt через `api-common`, чтобы защитиь и прямые вызовы.
- Booking и Hotel испоользуют отдельные базы в памяти. При сбое Booking отменяет бронь и запрашивает освобождение номера.
- Hotel блокирует строку номера на время проверки дат чтобы исключить двойное бронирование.
