package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.CurrentWeatherEvent;
import com.example.weatherpersistence.repository.WeatherObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class CurrentWeatherMessageConsumer {

    private static final Logger log = LoggerFactory.getLogger(CurrentWeatherMessageConsumer.class);

    private final WeatherObservationRepository repository;

    public CurrentWeatherMessageConsumer(WeatherObservationRepository repository) {
        this.repository = repository;
    }

    @RabbitListener(queues = RabbitMQConfig.CURRENT_PERSISTENCE_QUEUE)
    public void consume(CurrentWeatherEvent event) {
        validate(event);

        boolean saved;
        try {
            saved = repository.saveCurrent(event);
        } catch (RuntimeException exception) {
            log.error("Failed to persist current weather event. Event ID: {}, Province: {}",
                    event.eventId(), event.payload().province().name(), exception);
            throw exception;
        }
        if (saved) {
            log.debug("Current weather event saved. Event ID: {}, Province: {}",
                    event.eventId(), event.payload().province().name());
        } else {
            log.warn("Duplicate current weather event ignored. Event ID: {}", event.eventId());
        }
    }

    private void validate(CurrentWeatherEvent event) {
        if (event == null || event.eventId() == null || event.eventType() == null
                || !"weather.current.created".equals(event.eventType())
                || event.schemaVersion() <= 0 || event.occurredAt() == null
                || event.source() == null || event.payload() == null
                || event.payload().province() == null || event.payload().current() == null
                || event.payload().timezone() == null) {
            throw new IllegalArgumentException("Invalid current weather event.");
        }
    }
}
