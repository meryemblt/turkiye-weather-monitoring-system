
package com.example.weathercollector.monitor;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
import com.example.weathercollector.messaging.mapper.WeatherEventMapper;
import com.example.weathercollector.messaging.publisher.CurrentWeatherEventPublisher;
import com.example.weathercollector.province.Province;
import com.example.weathercollector.province.ProvinceLoader;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CurrentWeatherSchedulerTest {

    @Mock
    private ProvinceLoader provinceLoader;
    @Mock
    private OpenMeteoClient openMeteoClient;
    @Mock
    private WeatherEventMapper weatherEventMapper;
    @Mock
    private CurrentWeatherEventPublisher eventPublisher;

    private CurrentWeatherScheduler scheduler;
    private SimpleMeterRegistry meterRegistry;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger schedulerLogger;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();

        scheduler = new CurrentWeatherScheduler(
                provinceLoader, openMeteoClient,
                weatherEventMapper, eventPublisher, meterRegistry);

        schedulerLogger = (Logger) LoggerFactory.getLogger(CurrentWeatherScheduler.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        schedulerLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        schedulerLogger.detachAppender(logAppender);
        logAppender.stop();
        meterRegistry.close();
    }

    @Test
    void loadsAllProvincesFetchesCurrentAndPublishesOneEventPerProvince() {
        List<Province> provinces = provinces(81);
        List<OpenMeteoResponse> responses = responses(81);
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchCurrentWeather(provinces)).thenReturn(responses);

        List<CurrentWeatherEvent> events = new ArrayList<>();
        for (int i = 0; i < provinces.size(); i++) {
            CurrentWeatherEvent event = currentEvent();
            events.add(event);
            when(weatherEventMapper.toCurrentEvent(provinces.get(i), responses.get(i))).thenReturn(event);
            doNothing().when(eventPublisher).publish(event);
        }

        scheduler.collectCurrentWeather();

        verify(openMeteoClient).fetchCurrentWeather(provinces);
        for (int i = 0; i < provinces.size(); i++) {
            verify(weatherEventMapper).toCurrentEvent(provinces.get(i), responses.get(i));
            verify(eventPublisher).publish(events.get(i));
        }

        assertThat(logAppender.list)
                .anySatisfy(entry -> assertThat(entry.getFormattedMessage())
                        .contains("collection completed", "81"));

        assertThat(meterRegistry.get("weather.current.collection.success").counter().count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.get("weather.current.collection.failure").counter().count())
                .isZero();
        assertThat(meterRegistry.get("weather.current.events.published").counter().count())
                .isEqualTo(81.0);
        assertThat(meterRegistry.get("weather.current.collection.duration").timer().count())
                .isEqualTo(1);

        verifyNoMoreInteractions(openMeteoClient);
    }

    @Test
    void logsApiFailureAndAllowsAnotherScheduledInvocation() {
        List<Province> provinces = provinces(81);
        List<OpenMeteoResponse> responses = responses(81);
        when(provinceLoader.loadProvinces()).thenReturn(provinces);
        when(openMeteoClient.fetchCurrentWeather(provinces))
                .thenThrow(new IllegalStateException("API unavailable"))
                .thenReturn(responses);

        assertThatThrownBy(scheduler::collectCurrentWeather)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("API unavailable");

        assertThat(logAppender.list)
                .anySatisfy(entry -> assertThat(entry.getFormattedMessage())
                        .contains("Current weather collection failed"));

        List<CurrentWeatherEvent> events = new ArrayList<>();
        for (int i = 0; i < provinces.size(); i++) {
            CurrentWeatherEvent event = currentEvent();
            events.add(event);
            when(weatherEventMapper.toCurrentEvent(provinces.get(i), responses.get(i))).thenReturn(event);
            doNothing().when(eventPublisher).publish(event);
        }

        scheduler.collectCurrentWeather();

        verify(openMeteoClient, org.mockito.Mockito.times(2)).fetchCurrentWeather(provinces);
        for (CurrentWeatherEvent event : events) {
            verify(eventPublisher).publish(event);
        }

        assertThat(meterRegistry.get("weather.current.collection.success").counter().count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.get("weather.current.collection.failure").counter().count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.get("weather.current.events.published").counter().count())
                .isEqualTo(81.0);
        assertThat(meterRegistry.get("weather.current.collection.duration").timer().count())
                .isEqualTo(2);
    }

    private List<Province> provinces(int count) {
        List<Province> provinces = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Province province = new Province();
            province.setPlateCode(i + 1);
            province.setName("Province " + (i + 1));
            province.setLatitude(10.0 + i);
            province.setLongitude(20.0 + i);
            provinces.add(province);
        }
        return provinces;
    }

    private List<OpenMeteoResponse> responses(int count) {
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> new OpenMeteoResponse())
                .toList();
    }

    private CurrentWeatherEvent currentEvent() {
        return new CurrentWeatherEvent(UUID.randomUUID(), "weather.current.created", 1,
                java.time.Instant.now(), "weather-collector-service", null);
    }
}
