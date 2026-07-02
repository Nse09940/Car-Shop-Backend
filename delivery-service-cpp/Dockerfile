FROM debian:bookworm-slim

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        build-essential \
        ca-certificates \
        cmake \
        librdkafka-dev \
        libpqxx-dev \
        nlohmann-json3-dev \
        pkg-config \
        uuid-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY delivery-service-cpp ./delivery-service-cpp

WORKDIR /app/delivery-service-cpp
RUN cmake -S . -B build -DCMAKE_BUILD_TYPE=Release -DBUILD_TESTING=OFF \
    && cmake --build build -j

CMD ["./build/bin/delivery-service-cpp"]
