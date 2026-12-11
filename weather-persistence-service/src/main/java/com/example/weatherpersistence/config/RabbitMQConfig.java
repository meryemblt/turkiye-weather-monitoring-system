package com.example.weatherpersistence.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.ApplicationRunner;

import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.rabbit.annotation.EnableRabbit;

@Configuration
@EnableRabbit
public class RabbitMQConfig {

    public static final String WEATHER_EVENTS_EXCHANGE = "weather.events";

    public static final String WEATHER_PERSISTENCE_QUEUE = "weather.persistence.queue";

    private static final String WEATHER_CREATED_ROUTING_KEY = "weather.observation.created";

    private static final String WEATHER_DEAD_EXCHANGE = "weather.dead";

    private static final String WEATHER_PERSISTENCE_DLQ = "weather.persistence.dlq";

    private static final String WEATHER_FAILED_ROUTING_KEY = "weather.observation.failed";

    private static final String MODEL_RUN_DISCOVERED_ROUTING_KEY = "model.run.discovered";

    public static final String MODEL_RUN_INGESTION_QUEUE = "model.run.ingestion.queue";

    private static final String MODEL_RUN_INGESTION_DLQ = "model.run.ingestion.dlq";

    private static final String MODEL_RUN_FAILED_ROUTING_KEY = "model.run.failed";

    public static final String CURRENT_PERSISTENCE_QUEUE = "weather.current.persistence.queue";

    private static final String CURRENT_CREATED_ROUTING_KEY = "weather.current.created";

    private static final String CURRENT_PERSISTENCE_DLQ = "weather.current.persistence.dlq";

    private static final String CURRENT_FAILED_ROUTING_KEY = "weather.current.failed";

    public static final String FORECAST_PERSISTENCE_QUEUE = "weather.forecast.persistence.queue";

    private static final String FORECAST_CREATED_ROUTING_KEY = "weather.forecast.created";

    private static final String FORECAST_PERSISTENCE_DLQ = "weather.forecast.persistence.dlq";

    private static final String FORECAST_FAILED_ROUTING_KEY = "weather.forecast.failed";

    public static final String MODEL_RUN_FETCH_QUEUE = "model.run.fetch.queue";

    public static final String MODEL_RUN_FETCH_REQUEST_ROUTING_KEY = "model.run.fetch.request";

    private static final String MODEL_RUN_FETCH_DLQ = "model.run.fetch.dlq";

    private static final String MODEL_RUN_FETCH_FAILED_ROUTING_KEY = "model.run.fetch.failed";

    public static final String MODEL_RUN_FETCH_ERROR_QUEUE = "model.run.fetch.error.queue";

    public static final String MODEL_RUN_FETCH_ERROR_ROUTING_KEY = "model.run.fetch.error";

    private static final String MODEL_RUN_FETCH_ERROR_DLQ = "model.run.fetch.error.dlq";

    private static final String MODEL_RUN_FETCH_ERROR_FAILED_ROUTING_KEY = "model.run.fetch.error.failed";

    // Main Exchange
    @Bean
    public TopicExchange weatherEventsExchange() {
        return new TopicExchange(WEATHER_EVENTS_EXCHANGE,
                true,
                false);
    }

    // Dead Letter Exchange
    @Bean
    public DirectExchange weatherDeadExchange() {
        return new DirectExchange(WEATHER_DEAD_EXCHANGE,
                true,
                false);
    }

    // Main Queue
    @Bean
    public Queue weatherPersistenceQueue() {
        return QueueBuilder
                .durable(WEATHER_PERSISTENCE_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(WEATHER_FAILED_ROUTING_KEY)
                .build();
    }

    // Dead Letter Queue
    @Bean
    public Queue weatherPersistenceDlq() {
        return QueueBuilder
                .durable(WEATHER_PERSISTENCE_DLQ)
                .build();
    }

    // Main Queue Binding
    @Bean
    public Binding weatherPersistenceBinding() {
        return BindingBuilder
                .bind(weatherPersistenceQueue())
                .to(weatherEventsExchange())
                .with(WEATHER_CREATED_ROUTING_KEY);
    }

    // Dead Letter Queue Binding
    @Bean
    public Binding weatherDeadLetterBinding() {
        return BindingBuilder
                .bind(weatherPersistenceDlq())
                .to(weatherDeadExchange())
                .with(WEATHER_FAILED_ROUTING_KEY);
    }

    // RabbitMQ Admin
    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    // Initialize RabbitMQ topology
    @Bean
    public ApplicationRunner declareRabbitTopology(
            RabbitAdmin rabbitAdmin) {

        return args -> {
            rabbitAdmin.initialize();
            System.out.println("RabbitMQ topology initialized successfully.");
        };
    }

    @Bean
    public MessageConverter jacksonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @Bean
    public Queue modelRunIngestionQueue() {
        return QueueBuilder
                .durable(MODEL_RUN_INGESTION_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(MODEL_RUN_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue modelRunIngestionDlq() {
        return QueueBuilder
                .durable(MODEL_RUN_INGESTION_DLQ)
                .build();
    }

    @Bean
    public Binding modelRunIngestionBinding() {
        return BindingBuilder
                .bind(modelRunIngestionQueue())
                .to(weatherEventsExchange())
                .with(MODEL_RUN_DISCOVERED_ROUTING_KEY);
    }

    @Bean
    public Binding modelRunDeadLetterBinding() {
        return BindingBuilder
                .bind(modelRunIngestionDlq())
                .to(weatherDeadExchange())
                .with(MODEL_RUN_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue currentWeatherPersistenceQueue() {
        return QueueBuilder
                .durable(CURRENT_PERSISTENCE_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(CURRENT_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue currentWeatherPersistenceDlq() {
        return QueueBuilder.durable(CURRENT_PERSISTENCE_DLQ).build();
    }

    @Bean
    public Binding currentWeatherPersistenceBinding() {
        return BindingBuilder
                .bind(currentWeatherPersistenceQueue())
                .to(weatherEventsExchange())
                .with(CURRENT_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding currentWeatherDeadLetterBinding() {
        return BindingBuilder
                .bind(currentWeatherPersistenceDlq())
                .to(weatherDeadExchange())
                .with(CURRENT_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue forecastWeatherPersistenceQueue() {
        return QueueBuilder
                .durable(FORECAST_PERSISTENCE_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(FORECAST_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue forecastWeatherPersistenceDlq() {
        return QueueBuilder.durable(FORECAST_PERSISTENCE_DLQ).build();
    }

    @Bean
    public Binding forecastWeatherPersistenceBinding() {
        return BindingBuilder
                .bind(forecastWeatherPersistenceQueue())
                .to(weatherEventsExchange())
                .with(FORECAST_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding forecastWeatherDeadLetterBinding() {
        return BindingBuilder
                .bind(forecastWeatherPersistenceDlq())
                .to(weatherDeadExchange())
                .with(FORECAST_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue modelRunFetchQueue() {
        return QueueBuilder
                .durable(MODEL_RUN_FETCH_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(MODEL_RUN_FETCH_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue modelRunFetchDlq() {
        return QueueBuilder.durable(MODEL_RUN_FETCH_DLQ).build();
    }

    @Bean
    public Binding modelRunFetchRequestBinding() {
        return BindingBuilder
                .bind(modelRunFetchQueue())
                .to(weatherEventsExchange())
                .with(MODEL_RUN_FETCH_REQUEST_ROUTING_KEY);
    }

    @Bean
    public Binding modelRunFetchDeadLetterBinding() {
        return BindingBuilder
                .bind(modelRunFetchDlq())
                .to(weatherDeadExchange())
                .with(MODEL_RUN_FETCH_FAILED_ROUTING_KEY);
    }

    @Bean
    public Queue modelRunFetchErrorQueue() {
        return QueueBuilder
                .durable(MODEL_RUN_FETCH_ERROR_QUEUE)
                .deadLetterExchange(WEATHER_DEAD_EXCHANGE)
                .deadLetterRoutingKey(MODEL_RUN_FETCH_ERROR_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue modelRunFetchErrorDlq() {
        return QueueBuilder.durable(MODEL_RUN_FETCH_ERROR_DLQ).build();
    }

    @Bean
    public Binding modelRunFetchErrorBinding() {
        return BindingBuilder
                .bind(modelRunFetchErrorQueue())
                .to(weatherEventsExchange())
                .with(MODEL_RUN_FETCH_ERROR_ROUTING_KEY);
    }

    @Bean
    public Binding modelRunFetchErrorDeadLetterBinding() {
        return BindingBuilder
                .bind(modelRunFetchErrorDlq())
                .to(weatherDeadExchange())
                .with(MODEL_RUN_FETCH_ERROR_FAILED_ROUTING_KEY);
    }
}
