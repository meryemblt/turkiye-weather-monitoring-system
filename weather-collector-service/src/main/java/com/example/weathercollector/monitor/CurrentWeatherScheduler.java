package com.example.weathercollector.monitor;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
import com.example.weathercollector.messaging.mapper.WeatherEventMapper;
import com.example.weathercollector.messaging.publisher.CurrentWeatherEventPublisher;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class CurrentWeatherScheduler {

    private static final Logger log = LoggerFactory.getLogger(CurrentWeatherScheduler.class);

    private final ProvinceLoader provinceLoader;
    private final OpenMeteoClient openMeteoClient;
    private final WeatherEventMapper weatherEventMapper;
    private final CurrentWeatherEventPublisher eventPublisher;

    public CurrentWeatherScheduler(
            ProvinceLoader provinceLoader,
            OpenMeteoClient openMeteoClient,
            WeatherEventMapper weatherEventMapper,
            CurrentWeatherEventPublisher eventPublisher) {
        this.provinceLoader = provinceLoader;
        this.openMeteoClient = openMeteoClient;
        this.weatherEventMapper = weatherEventMapper;
        this.eventPublisher = eventPublisher;
    }

    @Scheduled(
            fixedDelayString = "${weather.current.collection-interval-ms:900000}",
            initialDelayString = "${weather.current.collection-initial-delay-ms:10000}")
    public void collectCurrentWeather() {
        int publishedCount = 0;
        try {
            List<Province> provinces = provinceLoader.loadProvinces();
            List<OpenMeteoResponse> responses = openMeteoClient.fetchCurrentWeather(provinces);

            for (int i = 0; i < provinces.size(); i++) {
                CurrentWeatherEvent event = weatherEventMapper.toCurrentEvent(provinces.get(i), responses.get(i));
                eventPublisher.publish(event);
                publishedCount++;
            }

            log.info("Current weather collection completed. Published events: {}", publishedCount);
        } catch (RuntimeException ex) {
            log.error("Current weather collection failed after publishing {} events.", publishedCount, ex);
            throw ex;
        }
    }
}
