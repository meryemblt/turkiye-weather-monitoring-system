package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.ForecastWeatherEvent;
import com.example.weatherpersistence.repository.WeatherObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class ForecastWeatherMessageConsumer {

    private static final Logger log = LoggerFactory.getLogger(ForecastWeatherMessageConsumer.class);

    private final WeatherObservationRepository repository;

    public ForecastWeatherMessageConsumer(WeatherObservationRepository repository) {
        this.repository = repository;
    }

    @RabbitListener(queues = RabbitMQConfig.FORECAST_PERSISTENCE_QUEUE)
    public void consume(ForecastWeatherEvent event) {
        validate(event);

        boolean saved;
        try {
            saved = repository.saveForecast(event);
        } catch (RuntimeException exception) {
            log.error("Failed to persist forecast weather event. Event ID: {}, Request ID: {}, Run: {}, Province: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime(),
                    event.payload().province().name(), exception);
            throw exception;
        }
        if (saved) {
            log.debug("Forecast weather event saved. Event ID: {}, Request ID: {}, Run: {}, Province: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime(),
                    event.payload().province().name());
        } else {
            log.warn("Duplicate forecast weather event ignored. Event ID: {}, Request ID: {}, Run: {}, Province: {}",
                    event.eventId(), event.requestId(), event.runInitialisationTime(),
                    event.payload().province().name());
        }
    }

    private void validate(ForecastWeatherEvent event) {
        if (event == null || event.eventId() == null || event.eventType() == null
                || !"weather.forecast.created".equals(event.eventType())
                || event.schemaVersion() <= 0 || event.occurredAt() == null
                || event.source() == null || event.requestId() == null || event.runInitialisationTime() == null
                || event.payload() == null || event.payload().province() == null
                || event.payload().hourlyForecast() == null || event.payload().timezone() == null) {
            throw new IllegalArgumentException("Invalid forecast weather event.");
        }
    }
}
