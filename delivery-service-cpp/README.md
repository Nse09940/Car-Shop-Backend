# delivery-service-cpp

`delivery-service-cpp` plans order handover after the warehouse flow is complete.

It consumes `DELIVERY_PLANNING_REQUESTED` from `delivery.commands`, reserves capacity in one of the stores, and publishes either `ORDER_READY_FOR_HANDOVER` or `DELIVERY_PLANNING_FAILED` to `delivery.events`.

The service owns only delivery data. It never updates `order-service` tables directly.

## Runtime

Environment variables:

- `APP_DB_HOST`
- `APP_DB_PORT`
- `APP_DB_NAME`
- `APP_DB_USER`
- `APP_DB_PASSWORD`
- `APP_KAFKA_BOOTSTRAP_SERVERS`
- `APP_CONSUMER_GROUP`
- `APP_WORKER_THREADS`
- `APP_QUEUE_CAPACITY`
- `APP_OUTBOX_INTERVAL_MS`

The MVP uses `std::thread` workers behind a bounded queue. Kafka polling, worker execution, and outbox publishing run independently.
