# Türkiye Weather Monitoring System

A microservices-based weather monitoring system that collects current weather conditions and hourly forecasts for all 81 provinces of Türkiye using the Open-Meteo API.

The project is designed to demonstrate an end-to-end data collection pipeline using Java, Spring Boot, RabbitMQ, PostgreSQL, and Docker.

## Project Overview

The system is designed around two independent Spring Boot microservices:

- **Weather Collector Service:** Collects weather data from Open-Meteo, processes API responses, validates the data, and publishes messages to RabbitMQ.
- **Weather Persistence Service:** Consumes weather messages from RabbitMQ and stores the collected data in PostgreSQL.

The services communicate asynchronously through RabbitMQ rather than calling each other directly.

## System Architecture

### Target Architecture

```mermaid
flowchart TD
    A[Open-Meteo API] --> B[Weather Collector Service]
    B --> C[RabbitMQ]
    C --> D[Weather Persistence Service]
    D --> E[(PostgreSQL)]
```

### Current Infrastructure

Docker Compose currently defines two independent infrastructure services:

- PostgreSQL 18
- RabbitMQ 4 with Management Plugin

The Java RabbitMQ integration and the persistence microservice are still under development.

## Technologies

| Technology | Purpose |
|---|---|
| Java 17 | Application development |
| Spring Boot 4.2.0 | Microservice framework |
| Maven | Dependency and build management |
| Jackson 3 | JSON deserialization |
| Spring RestClient | HTTP communication |
| Spring AMQP | Planned RabbitMQ integration |
| RabbitMQ 4 | Message broker |
| PostgreSQL 18 | Data storage |
| Spring Data JPA | Planned database access |
| Docker | Containerization |
| Docker Compose | Infrastructure management |

## Implemented Features

### Weather Collector Service

- Spring Boot application initialized.
- Türkiye's 81 provinces loaded from a JSON resource.
- Province information includes:
  - Plate code
  - Province name
  - Latitude
  - Longitude
- Province data validation, including unique and complete plate codes.
- Open-Meteo API integration using Spring RestClient.
- Multi-location API requests for all 81 provinces.
- Current weather and hourly forecast data collection.
- JSON response mapping to Java DTOs.
- Validation of response counts and hourly forecast arrays.

### Weather Parameters

The collector retrieves the following 12 meteorological parameters:

1. `temperature_2m`
2. `relative_humidity_2m`
3. `apparent_temperature`
4. `precipitation`
5. `rain`
6. `snowfall`
7. `weather_code`
8. `cloud_cover`
9. `pressure_msl`
10. `wind_speed_10m`
11. `wind_direction_10m`
12. `wind_gusts_10m`

Current weather data is represented using individual values, while hourly forecast data is represented using lists of values.

The current configuration requests 24 hours of hourly forecast data.

### Infrastructure

- PostgreSQL container configured with Docker Compose.
- RabbitMQ container configured with Docker Compose.
- Persistent Docker volumes for both services.
- Health checks for infrastructure services.
- Environment variables used for database and broker credentials.

## Project Structure

```text
open-meteo/
│
├── README.md
├── .gitignore
├── .env.example
├── docker-compose.yml
│
└── weather-collector-service/
    ├── pom.xml
    ├── mvnw
    ├── mvnw.cmd
    ├── .mvn/
    │   └── wrapper/
    │       └── maven-wrapper.properties
    │
    └── src/
        └── main/
            ├── java/
            │   └── com/example/weathercollector/
            │       ├── WeatherCollectorServiceApplication.java
            │       ├── OpenMeteoApiTestRunner.java
            │       ├── client/
            │       │   └── OpenMeteoClient.java
            │       ├── dto/
            │       │   ├── OpenMeteoResponse.java
            │       │   ├── CurrentWeatherDto.java
            │       │   └── HourlyWeatherDto.java
            │       └── province/
            │           ├── Province.java
            │           ├── ProvinceLoader.java
            │           └── ProvinceStartupCheck.java
            │
            └── resources/
                ├── application.properties
                └── data/
                    └── provinces.json
```

## Getting Started

### Prerequisites

- Java 17
- Docker
- Docker Compose
- Git

### 1. Clone the Repository

```bash
git clone https://github.com/<YOUR_GITHUB_USERNAME>/turkiye-weather-monitoring-system.git

cd turkiye-weather-monitoring-system
```

### 2. Configure Environment Variables

Create your local environment file:

```bash
cp .env.example .env
```

Edit `.env` and define your own passwords:

```env
POSTGRES_PASSWORD=your_postgres_password
RABBITMQ_PASSWORD=your_rabbitmq_password
```

**Never commit the real `.env` file to GitHub.**

### 3. Start Infrastructure Services

```bash
docker compose up -d
```

Check container status:

```bash
docker compose ps
```

### 4. Access Services

| Service | Address |
|---|---|
| PostgreSQL | localhost:5432 |
| RabbitMQ AMQP | localhost:5672 |
| RabbitMQ Management | http://localhost:15672 |

RabbitMQ Management credentials are configured through the environment variables.

The default username configured by Docker Compose is `mantis`.

### 5. Run Weather Collector Service

```bash
cd weather-collector-service

./mvnw clean spring-boot:run
```

The current development implementation uses a temporary startup test runner to collect and validate weather data.

An active internet connection is required to access the Open-Meteo API.

## Planned Features

The following features are part of the development roadmap and have not yet been implemented:

- RabbitMQ message contract and message DTOs.
- JSON serialization and deserialization tests.
- Topic Exchange, routing keys, queues, and bindings.
- Weather message publisher.
- Publisher confirms and persistent messages.
- Weather Persistence Service.
- RabbitMQ message consumers.
- PostgreSQL entity and repository implementations.
- Database transactions and idempotency.
- Message acknowledgement, retry, and Dead Letter Queue.
- Automated data collection with scheduled tasks.
- Integration and end-to-end tests.
- Architecture and development documentation.

## Planned Database Structure

The current database design includes the following planned tables:

- `provinces`
- `current_weather`
- `forecast_runs`
- `hourly_forecast`

Historical forecast runs are intended to be preserved to support comparisons between forecast versions.

## Development Status

The project is under active development.

The Weather Collector Service successfully retrieves current weather and 24-hour forecasts for all 81 provinces of Türkiye.

The Docker infrastructure for PostgreSQL and RabbitMQ is configured separately. Application-level messaging and persistence integration are the next development milestones.

## Data Sources

Weather data is provided by the [Open-Meteo API](https://open-meteo.com/).

The source and licensing information for the province coordinate dataset should be documented before the first public release.

## License

No license has been selected yet.
