package com.example.weatherpersistence.consumer;

import com.example.weatherpersistence.config.RabbitMQConfig;
import com.example.weatherpersistence.dto.WeatherObservationEvent;
import com.example.weatherpersistence.repository.WeatherObservationRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class WeatherMessageConsumer {

    private static final Logger log = LoggerFactory.getLogger(WeatherMessageConsumer.class);

    private final WeatherObservationRepository repository;

    public WeatherMessageConsumer(
            WeatherObservationRepository repository) {

        this.repository = repository;
    }

    @RabbitListener(queues = RabbitMQConfig.WEATHER_PERSISTENCE_QUEUE)
    public void consume(WeatherObservationEvent event) {

        if (event == null) {
            throw new IllegalArgumentException(
                    "Received weather event cannot be null.");
        }

        boolean saved = repository.save(event);

        if (saved) {

            log.info(
                    "Weather event saved successfully. Event ID: {}, Province: {}",
                    event.eventId(),
                    event.payload().province().name());

        } else {

            log.warn(
                    "Duplicate weather event ignored. Event ID: {}",
                    event.eventId());
        }
    }
}