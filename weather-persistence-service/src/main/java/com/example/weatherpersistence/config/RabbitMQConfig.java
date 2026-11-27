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

    private static final String WEATHER_EVENTS_EXCHANGE = "weather.events";

    public static final String WEATHER_PERSISTENCE_QUEUE = "weather.persistence.queue";

    private static final String WEATHER_CREATED_ROUTING_KEY = "weather.observation.created";

    private static final String WEATHER_DEAD_EXCHANGE = "weather.dead";

    private static final String WEATHER_PERSISTENCE_DLQ = "weather.persistence.dlq";

    private static final String WEATHER_FAILED_ROUTING_KEY = "weather.observation.failed";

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
}