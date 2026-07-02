# Car-Shop-Backend

## Стек

- `Java 21`
- `C++20`
- `Spring Boot 3.3`
- `Spring Web`
- `Spring Data JPA`
- `Spring Security`
- `JWT`
- `Keycloak`
- `PostgreSQL`
- `Liquibase`
- `Apache Kafka`
- `gRPC`
- `Protocol Buffers`
- `CMake`
- `librdkafka`
- `libpqxx`
- `MapStruct`
- `Gradle Multi-Module`
- `JUnit 5`
- `Mockito`
- `GoogleTest`
- `C++20 Coroutines`
- `Testcontainers`
- `OpenAPI`
- `Docker`

## О проекте

`Car-Shop-Backend` — микросервисный backend для автосалона. Сервисы взаимодействуют через `Kafka` и `gRPC`, построены на гексагональной архитектуре , используют `JWT`-аутентификацию и ролевую `Security`, а межсервисные изменения состояний публикуются с помощью `outbox pattern`.

Система разделена на два Java-сервиса с отдельными БД и отдельный C++ микросервис доставки:

- `order-service` — заказы, статусы, конфигуратор, тест-драйвы, менеджерский контур.
- `storage-service` — автомобили, детали, резервирование, списание, сборочные задания.
- `delivery-service-cpp` — C++20 event-driven сервис планирования выдачи заказа: магазины/пункты выдачи, слоты, capacity, delivery tasks.
- `shared-contracts` — общие контракты: Kafka-события (`EventEnvelope`, `EventType`, `OrderType`, payload-объекты) и `gRPC`-proto.

У Java-сервисов гексагональная архитектура:

- `application` — сервисы , порты;
- `domain` — бизнес-логика;
- `infrastructure` — JPA, Kafka, gRPC, Security, клиенты межсервисного взаимодействия;
- `presentation` — REST API.

`delivery-service-cpp` вынесен в отдельный C++-контур:

- `config` — конфигурация из environment variables;
- `domain` — `DeliveryCommand`, `SlotCandidate`;
- `concurrency` — `BlockingQueue` и `WorkerPool` на `std::thread`;
- `coroutines` — `Generator`, `Task`, `SleepAwaiter` для C++20 coroutines;
- `messaging` — Kafka consumer/producer и JSON mapper;
- `persistence` — PostgreSQL schema, seed магазинов и слотов;
- `service` — `DeliveryPlanner`.

## Взаимодействие сервисов

В проекте используются два типа межсервисного взаимодействия:

- gRPC — для синхронных `read-only` запросов между сервисами;
- Kafka — для асинхронной обработки событий.

Текущий gRPC-контракт `StorageCarService` (порт `9090` у `storage-service`) включает:

- `ListAvailableCars` — список доступных авто;
- `GetAvailableCar` — карточка доступного авто по id;
- `GetCarState` — состояние авто (`available`, `available_for_test_drive`) для сценария test-drive.

### Заказ автомобиля из наличия

1. Клиент создаёт заказ в `order-service`.
2. Сервис сохраняет `StockCarOrder` со статусом `CREATED`.
3. В той же транзакции пишет в `outbox_events` событие `STOCK_CAR_RESERVATION_REQUESTED`.
4. `OrderOutboxPublisher` публикует событие в `order.events`.
5. `storage-service` получает событие, проверяет наличие автомобиля и резервирует его: `available=false`.
6. После этого `storage-service` публикует `STOCK_CAR_RESERVATION_COMPLETED` или `STOCK_CAR_RESERVATION_REJECTED`.
7. `order-service` обрабатывает ответ склада и переводит заказ либо в `MANAGER_APPROVED`, либо в `CANCELLED`.

После оплаты поток продолжается аналогично:

1. При переходе в `PAID` `order-service` пишет `STOCK_CAR_WRITE_OFF_REQUESTED`.
2. `storage-service` завершает списание автомобиля и публикует `STOCK_CAR_WRITE_OFF_COMPLETED` или `STOCK_CAR_WRITE_OFF_REJECTED`.
3. `order-service` переводит заказ в `AWAITING_DELIVERY` либо отменяет его.

### Кастомный заказ

1. Клиент создаёт заказ с набором опций.
2. `order-service` валидирует совместимость через `CompatibilityPolicy`, считает цену и собирает `requiredParts`.
3. Заказ сохраняется со статусом `CREATED`, затем в outbox пишется `CUSTOM_ORDER_PARTS_RESERVATION_REQUESTED`.
4. `storage-service` получает событие и проверяет, хватает ли деталей.
5. Если деталей хватает, они резервируются, а `assembly_order` переводится в `RESERVED`.
6. В ответ публикуется `CUSTOM_ORDER_PARTS_RESERVATION_COMPLETED`; если деталей не хватает — `CUSTOM_ORDER_PARTS_RESERVATION_REJECTED`.
7. `order-service` переводит заказ в `WAREHOUSE_APPROVED` либо `CANCELLED`.

После оплаты:

1. `order-service` публикует `CUSTOM_ORDER_EXECUTION_REQUESTED`.
2. `storage-service` не резервирует детали повторно, а списывает уже зарезервированные и переводит сборку в `IN_PROGRESS`.
3. В ответ публикуется `CUSTOM_ORDER_EXECUTION_COMPLETED` (или `CUSTOM_ORDER_EXECUTION_REJECTED` при ошибке).
4. `order-service` переводит заказ в `AWAITING_DELIVERY`.

### Планирование выдачи заказа

После перехода stock/custom заказа в `AWAITING_DELIVERY` подключается `delivery-service-cpp`:

1. `order-service` пишет в outbox событие `DELIVERY_PLANNING_REQUESTED`.
2. `OrderOutboxPublisher` публикует команду в `delivery.commands`.
3. `delivery-service-cpp` читает команду через Kafka consumer.
4. Сервис проверяет `processed_events`, чтобы повторная доставка Kafka-сообщения не создала дубль.
5. В своей БД сервис создаёт или находит `delivery_task` по `orderId`.
6. `DeliveryPlanner` выбирает активный магазин/пункт выдачи и ближайший свободный слот.
7. Слот резервируется атомарным SQL-обновлением `reserved = reserved + 1`, но только если `reserved < capacity`.
8. `delivery_task` переводится в `READY_FOR_HANDOVER`, а событие `ORDER_READY_FOR_HANDOVER` сохраняется в C++ outbox.
9. `KafkaOutboxPublisher` публикует результат в `delivery.events`.
10. `DeliveryEventConsumer` в `order-service` получает событие и вызывает `markOrderReadyForHandover(orderId, orderType)`.
11. `order-service` переводит заказ из `AWAITING_DELIVERY` в `READY_FOR_HANDOVER`.

Если свободный слот не найден, `delivery-service-cpp` публикует `DELIVERY_PLANNING_FAILED`. На текущем этапе `order-service` не отменяет заказ по этому событию, а логирует причину и сохраняет событие как обработанное.

Для отмены до запуска исполнения используется отдельный поток:

- `order-service` публикует `CUSTOM_ORDER_RESERVATION_RELEASE_REQUESTED` или `STOCK_CAR_RESERVATION_RELEASE_REQUESTED`;
- `storage-service` снимает резерв деталей;
- повторная обработка безопасна за счёт идемпотентности.

### Тест-драйв

Сценарий тест-драйва построен через синхронный gRPC-вызов:

1. Клиент создаёт заявку в `order-service`.
2. `order-service` вызывает `storage-service` по gRPC-методу `GetCarState`.
3. Проверяется, существует ли автомобиль, доступен ли он и включён ли в тест-драйвный пул.
4. Только после этого заявка сохраняется.

## Messaging и консистентность

### Outbox Pattern

В проекте реализован `outbox pattern`: доменное изменение и запись в `outbox_events` происходят в одной транзакции, а публикация в Kafka вынесена в отдельный scheduled publisher. Это исключает расхождение между зафиксированным состоянием в БД и отправкой события в брокер.

Java-сервисы используют scheduled publisher на Spring, а `delivery-service-cpp` использует собственный `KafkaOutboxPublisher`. В C++ сервисе publisher читает неопубликованные строки из `outbox_events`, отправляет их в Kafka и после успешной отправки помечает `published=true`.

Kafka topics:

- `order.events` — команды и события order-контекста;
- `storage.events` — ответы склада на резервирование, списание и сборку;
- `delivery.commands` — команды от `order-service` к `delivery-service-cpp`;
- `delivery.events` — результаты планирования выдачи от `delivery-service-cpp` к `order-service`.

### Идемпотентность

Kafka-consumer'ы сначала проверяют `processed_events` по `eventId`. Если событие уже обработано, оно игнорируется. Это делает повторную доставку безопасной.

В `delivery-service-cpp` дополнительно есть уникальность `delivery_tasks(order_id)`, поэтому повторная команда по тому же заказу не создаёт вторую задачу выдачи.

### Trace ID

Java-сервисы используют `TraceIdFilter` и `TraceIdProvider`:

- принимают `X-Trace-Id` из входящего запроса или генерируют новый;
- кладут его в `MDC`;
- передают тот же `traceId` в `EventEnvelope`.

`delivery-service-cpp` получает `traceId` из входящего `EventEnvelope`, сохраняет его в своих `processed_events`/`outbox_events` и передаёт дальше в `ORDER_READY_FOR_HANDOVER` или `DELIVERY_PLANNING_FAILED`.

Это позволяет связать HTTP/gRPC-запросы и Kafka-события одним `traceId`.

## Security

Оба сервиса используют Spring Security для валидации JWT-токенов, выпущенных `Keycloak`.

### Роли

В realm `auto-shop` используются роли:

- `USER`
- `MANAGER`
- `WAREHOUSE_ADMIN`
- `ADMIN`

Роли извлекаются из `realm_access.roles` через `KeycloakRealmRoleConverter`.

### Идентификация пользователя

Для бизнес-логики используется claim `app_user_id`:

- `SecurityCurrentUserProvider` читает его из JWT;
- значение должно быть `UUID`;
- этот `UUID` используется в проверках владельца заказа и при работе с доменными пользователями.

Это разделяет identity-провайдер и доменную модель пользователей.

### Авторизация в `order-service`

На уровне HTTP:

- `/api/admin/**` — `ADMIN`;
- создание заказов — `USER` или `ADMIN`;
- просмотр и изменение заказов — `USER`, `MANAGER`, `ADMIN`;
- создание тест-драйва — `USER` или `ADMIN`;
- просмотр заявок на тест-драйв — `MANAGER` или `ADMIN`.

На уровне application-сервисов:

- `order-service` дополнительно проверяет, что пользователь существует в app_users; если у него нет роли `ADMIN`, то для создания заказа и заявки на тест-драйв его доменная роль должна быть `CLIENT`.
- допустимые переходы статусов проверяются отдельно через `DefaultOrderTransitionPolicy`.

На уровне объекта:

- `OrderAccessEvaluator` проверяет владельца заказа;
- клиент может читать и оплачивать только свои заказы;
- клиент может отменять заказ только на разрешённых стадиях;
- менеджер может менять только разрешённые бизнес-статусы;
- администратор имеет полный доступ.

Авторизация сочетает ролевые проверки, ownership и контроль допустимого состояния заказа.

### Авторизация в `storage-service`

- `/api/assembly-orders/**` — `WAREHOUSE_ADMIN` или `ADMIN`;
- `/api/parts/**` — `WAREHOUSE_ADMIN` или `ADMIN`;
- остальной `/api/**` контур также ограничен ролями склада и администратора.

### `delivery-service-cpp`

`delivery-service-cpp` не предоставляет публичный REST API и не валидирует JWT. Он работает как внутренний Kafka consumer/producer: принимает команды из `delivery.commands`, пишет свои delivery tasks в отдельную БД и публикует результаты в `delivery.events`.

### Ошибки

Для `401` и `403` используются отдельные JSON handlers:

- `RestAuthenticationEntryPoint`
- `RestAccessDeniedHandler`

API возвращает JSON-ответы вместо стандартных HTML-страниц Spring Security.


## Тестирование

Есть несколько уровней тестов:

- unit-тесты для domain, policies, services, security components и repository-адаптеров;
- integration tests через `Testcontainers` для `PostgreSQL`, `Kafka`, gRPC-контрактов, миграций, security-ограничений и outbox-сценариев.
- GoogleTest-тесты для базовой C++ инфраструктуры `delivery-service-cpp`: JSON parsing, coroutine primitives (`Generator`, `Task`, `SleepAwaiter`) и `BlockingQueue`.

Покрыты в том числе:

- права владельца заказа;
- права менеджера, склада и администратора;
- резервирование и списание деталей;
- обработка Kafka-событий;
- delivery-события `DELIVERY_PLANNING_REQUESTED`, `ORDER_READY_FOR_HANDOVER`, `DELIVERY_PLANNING_FAILED`;
- применение Liquibase-миграций;
- security-поведение на HTTP-уровне.

Java-проверки:

```bash
./gradlew test
./gradlew integrationTest
```

Базовые C++ GoogleTest-проверки можно собрать без локальных `librdkafka`/`libpqxx`, отключив сборку основного приложения:

```bash
cmake -S delivery-service-cpp -B delivery-service-cpp/build-tests -DBUILD_DELIVERY_APP=OFF -DBUILD_TESTING=ON
cmake --build delivery-service-cpp/build-tests -j
ctest --test-dir delivery-service-cpp/build-tests --output-on-failure
```

Полная сборка `delivery-service-cpp` требует системные зависимости `librdkafka`, `libpqxx`, `nlohmann-json` и `uuid`; в Dockerfile они устанавливаются автоматически.
