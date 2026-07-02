cmake_minimum_required(VERSION 3.22)

project(delivery_service_cpp LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

find_package(PkgConfig REQUIRED)
find_package(nlohmann_json REQUIRED)

include(CTest)

option(BUILD_DELIVERY_APP "Build delivery-service-cpp executable" ON)

if (BUILD_DELIVERY_APP)
    pkg_check_modules(RDKAFKA REQUIRED IMPORTED_TARGET rdkafka)
    pkg_check_modules(RDKAFKAPP REQUIRED IMPORTED_TARGET rdkafka++)
    pkg_check_modules(PQXX REQUIRED IMPORTED_TARGET libpqxx)

    add_executable(delivery-service-cpp
            src/main.cpp
            src/config/AppConfig.cpp
            src/concurrency/WorkerPool.cpp
            src/coroutines/SleepAwaiter.cpp
            src/messaging/EventJsonMapper.cpp
            src/messaging/KafkaCommandConsumer.cpp
            src/messaging/KafkaOutboxPublisher.cpp
            src/persistence/Database.cpp
            src/service/DeliveryPlanner.cpp
            src/util/Shutdown.cpp
            src/util/Time.cpp
            src/util/Uuid.cpp)

    target_include_directories(delivery-service-cpp PRIVATE src)
    set_target_properties(delivery-service-cpp PROPERTIES
            RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/bin")

    target_link_libraries(delivery-service-cpp
            PRIVATE
            nlohmann_json::nlohmann_json
            PkgConfig::RDKAFKA
            PkgConfig::RDKAFKAPP
            PkgConfig::PQXX
            uuid
            pthread)

    target_compile_options(delivery-service-cpp PRIVATE -Wall -Wextra -Wpedantic)
endif ()

if (BUILD_TESTING)
    include(FetchContent)
    FetchContent_Declare(
            googletest
            URL https://github.com/google/googletest/archive/refs/tags/v1.15.2.zip
    )
    set(gtest_force_shared_crt ON CACHE BOOL "" FORCE)
    FetchContent_MakeAvailable(googletest)

    add_executable(delivery-service-cpp-tests
            tests/BlockingQueueTest.cpp
            tests/CoroutinePrimitivesTest.cpp
            tests/EventJsonMapperTest.cpp
            src/coroutines/SleepAwaiter.cpp
            src/messaging/EventJsonMapper.cpp)

    target_include_directories(delivery-service-cpp-tests PRIVATE src)
    target_link_libraries(delivery-service-cpp-tests
            PRIVATE
            GTest::gtest_main
            nlohmann_json::nlohmann_json
            pthread)

    target_compile_options(delivery-service-cpp-tests PRIVATE -Wall -Wextra -Wpedantic)

    include(GoogleTest)
    gtest_discover_tests(delivery-service-cpp-tests)
endif ()
