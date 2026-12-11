package com.example.weatherpersistence.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    private final RabbitMQConfig config = new RabbitMQConfig();

    @Test
    void declaresCurrentQueueAndDeadLetterTopology() {
        Queue queue = config.currentWeatherPersistenceQueue();
        Queue dlq = config.currentWeatherPersistenceDlq();
        Binding mainBinding = config.currentWeatherPersistenceBinding();
        Binding deadBinding = config.currentWeatherDeadLetterBinding();

        assertThat(queue.getName()).isEqualTo("weather.current.persistence.queue");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "weather.dead")
                .containsEntry("x-dead-letter-routing-key", "weather.current.failed");
        assertThat(dlq.getName()).isEqualTo("weather.current.persistence.dlq");
        assertThat(dlq.isDurable()).isTrue();
        assertBinding(mainBinding, "weather.events", queue.getName(), "weather.current.created");
        assertBinding(deadBinding, "weather.dead", dlq.getName(), "weather.current.failed");
    }

    @Test
    void declaresForecastQueueAndDeadLetterTopology() {
        Queue queue = config.forecastWeatherPersistenceQueue();
        Queue dlq = config.forecastWeatherPersistenceDlq();
        Binding mainBinding = config.forecastWeatherPersistenceBinding();
        Binding deadBinding = config.forecastWeatherDeadLetterBinding();

        assertThat(queue.getName()).isEqualTo("weather.forecast.persistence.queue");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "weather.dead")
                .containsEntry("x-dead-letter-routing-key", "weather.forecast.failed");
        assertThat(dlq.getName()).isEqualTo("weather.forecast.persistence.dlq");
        assertThat(dlq.isDurable()).isTrue();
        assertBinding(mainBinding, "weather.events", queue.getName(), "weather.forecast.created");
        assertBinding(deadBinding, "weather.dead", dlq.getName(), "weather.forecast.failed");
    }

    @Test
    void declaresModelRunFetchQueueAndDeadLetterTopology() {
        Queue queue = config.modelRunFetchQueue();
        Queue dlq = config.modelRunFetchDlq();
        Binding mainBinding = config.modelRunFetchRequestBinding();
        Binding deadBinding = config.modelRunFetchDeadLetterBinding();

        assertThat(queue.getName()).isEqualTo("model.run.fetch.queue");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "weather.dead")
                .containsEntry("x-dead-letter-routing-key", "model.run.fetch.failed");
        assertThat(dlq.getName()).isEqualTo("model.run.fetch.dlq");
        assertThat(dlq.isDurable()).isTrue();
        assertBinding(mainBinding, "weather.events", queue.getName(), "model.run.fetch.request");
        assertBinding(deadBinding, "weather.dead", dlq.getName(), "model.run.fetch.failed");
    }

    @Test
    void declaresModelRunFetchErrorQueueAndDeadLetterTopology() {
        Queue queue = config.modelRunFetchErrorQueue();
        Queue dlq = config.modelRunFetchErrorDlq();
        Binding mainBinding = config.modelRunFetchErrorBinding();
        Binding deadBinding = config.modelRunFetchErrorDeadLetterBinding();

        assertThat(queue.getName()).isEqualTo("model.run.fetch.error.queue");
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments())
                .containsEntry("x-dead-letter-exchange", "weather.dead")
                .containsEntry("x-dead-letter-routing-key", "model.run.fetch.error.failed");
        assertThat(dlq.getName()).isEqualTo("model.run.fetch.error.dlq");
        assertThat(dlq.isDurable()).isTrue();
        assertBinding(mainBinding, "weather.events", queue.getName(), "model.run.fetch.error");
        assertBinding(deadBinding, "weather.dead", dlq.getName(), "model.run.fetch.error.failed");
    }

    private void assertBinding(Binding binding, String exchange, String queue, String routingKey) {
        assertThat(binding.getExchange()).isEqualTo(exchange);
        assertThat(binding.getDestination()).isEqualTo(queue);
        assertThat(binding.getRoutingKey()).isEqualTo(routingKey);
    }
}
