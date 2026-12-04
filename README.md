# Türkiye Weather Intelligence Platform

An AI-powered weather platform that collects, stores, and analyzes weather data for all 81 provinces of Türkiye.

The project uses Java, Spring Boot, RabbitMQ, and PostgreSQL to build a reliable weather data pipeline. In the future, OpenSearch and Large Language Models (LLMs) will be added to help users explore weather data and ask questions using natural language.

## Project Overview

The main goal is not only to collect weather data but also to turn it into useful information.

The system collects current weather conditions, hourly forecasts, and weather model data from the Open-Meteo API. The data is stored in PostgreSQL and will later be indexed in OpenSearch for faster search and analysis.

An LLM-based assistant will use this data to understand user questions and provide clear, data-based answers.

### Example Questions

Users will be able to ask questions such as:

- What is the weather like in Ankara today? Is rain expected?
- I am traveling to Istanbul next week. What will the weather be like, and what should I pack?
- How much rain did Tokat receive last month?
- Which provinces had the highest temperatures last week?

## System Architecture

### Current Architecture

```mermaid
flowchart TD
    A[Open-Meteo API] --> B[Weather Collector Service]
    B --> C[RabbitMQ]
    C --> D[Weather Persistence Service]
    D --> E[(PostgreSQL)]
```

- **Weather Collector Service:** Collects weather data for all 81 provinces and sends it to RabbitMQ.
- **RabbitMQ:** Transfers messages between services.
- **Weather Persistence Service:** Receives weather messages and saves them in PostgreSQL.
- **PostgreSQL:** Stores current weather, hourly forecasts, and model run information.

### Planned AI Architecture

```mermaid
flowchart TD
    A[Open-Meteo API] --> B[Weather Collector Service]
    B --> C[RabbitMQ]
    C --> D[Weather Persistence Service]
    D --> E[(PostgreSQL)]
    E --> F[OpenSearch Indexing]
    F --> G[(OpenSearch)]
    G --> H[LLM Service]
    H --> I[User Questions and Answers]
```

PostgreSQL will be the main data store. OpenSearch will make weather data easier to search and analyze. The LLM will use the retrieved data to understand questions and generate useful answers.

## Technologies

| Technology | Purpose |
|---|---|
| Java 17 | Application development |
| Spring Boot 4.2.0 | Microservices |
| Maven | Build management |
| Spring RestClient | API requests |
| Spring AMQP | RabbitMQ integration |
| RabbitMQ 4 | Message communication |
| PostgreSQL 18 | Data storage |
| JDBC | Database access |
| Docker | Containerization |
| Docker Compose | Infrastructure setup |
| OpenSearch | Planned search and analysis |
| LLM | Planned natural language interaction |

## Implemented Features

### Weather Collector Service

- Spring Boot application setup.
- Loading and validating Türkiye's 81 provinces.
- Open-Meteo API integration.
- Multi-location weather requests.
- Current weather and hourly forecast collection.
- JSON response mapping and validation.
- ICON-EU model metadata retrieval.
- Model run detection and availability checks.
- Unit tests for model run detection.

### Weather Persistence Service

- Spring Boot application setup.
- RabbitMQ consumer integration.
- Shared JSON message structure between services.
- PostgreSQL database integration.
- Tables for weather events, current weather, and hourly forecasts.
- Transactional data saving.
- Duplicate event handling.
- Repository integration tests.
- Model run tracking table and database constraints.

### Collected Weather Data

The system collects 12 weather parameters:

- Temperature
- Relative humidity
- Apparent temperature
- Precipitation and rain
- Snowfall
- Weather code
- Cloud cover
- Atmospheric pressure
- Wind speed and direction
- Wind gusts

The current API test configuration requests 24 hours of hourly forecast data.

## Database Structure

The current database includes:

- `weather_event`: Weather event information.
- `current_weather`: Current weather data.
- `hourly_forecast`: Hourly forecast data.
- `model_run_ingestion`: Model run status and data collection progress.

Historical forecast data will be preserved to support future weather comparisons and analysis.

## Planned Features

- Automate weather collection for all 81 provinces.
- Complete model run tracking and retry management.
- Ensure all province data is saved successfully.
- Add more integration and end-to-end tests.
- Integrate OpenSearch for weather data indexing and search.
- Analyze historical weather data and forecast changes.
- Integrate an LLM for natural language questions.
- Build an API and user interface for the weather assistant.

## Project Structure

```text
open-meteo/
│
├── README.md
├── .env.example
├── docker-compose.yml
│
├── weather-collector-service/
│   └── src/
│
└── weather-persistence-service/
    └── src/
```

## Getting Started

### Requirements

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

```bash
cp .env.example .env
```

Set your database and RabbitMQ passwords in `.env`:

```env
POSTGRES_PASSWORD=your_postgres_password
RABBITMQ_PASSWORD=your_rabbitmq_password
```

**Never commit your real `.env` file to GitHub.**

### 3. Start Infrastructure

```bash
docker compose up -d
docker compose ps
```

### 4. Run the Services

Run each service in a separate terminal:

```bash
cd weather-collector-service
./mvnw spring-boot:run
```

```bash
cd weather-persistence-service
./mvnw spring-boot:run
```

An active internet connection is required to collect weather data from Open-Meteo.

## Development Status

The project is under active development.

The weather collection and persistence infrastructure has been established. The Collector Service retrieves weather data and ICON-EU model metadata, while the Persistence Service stores weather events in PostgreSQL.

The model run tracking workflow is currently being developed. OpenSearch integration, weather analytics, and the LLM-based assistant are planned for future stages.

## Data Sources

- [Open-Meteo API](https://open-meteo.com/)
- DWD ICON-EU weather model
- Türkiye province coordinate dataset (source and license information to be added).

## License

No license has been selected yet.
