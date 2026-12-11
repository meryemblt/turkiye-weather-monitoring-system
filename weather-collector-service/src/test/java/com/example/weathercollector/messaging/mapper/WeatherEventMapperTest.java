package com.example.weathercollector.messaging.mapper;

import com.example.weathercollector.dto.CurrentWeatherDto;
import com.example.weathercollector.dto.HourlyWeatherDto;
import com.example.weathercollector.dto.OpenMeteoResponse;
import com.example.weathercollector.messaging.dto.CurrentWeatherEvent;
import com.example.weathercollector.messaging.dto.ForecastWeatherEvent;
import com.example.weathercollector.province.Province;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WeatherEventMapperTest {

    private final WeatherEventMapper mapper = new WeatherEventMapper();

    @Test
    void mapsCurrentWeatherWithoutForecastDataOrRunTime() {
        Province province = province();
        OpenMeteoResponse response = responseWithCurrent();

        CurrentWeatherEvent event = mapper.toCurrentEvent(province, response);

        assertThat(event.eventType()).isEqualTo("weather.current.created");
        assertThat(event.payload().province().plateCode()).isEqualTo(6);
        assertThat(event.payload().current().temperature2m()).isEqualTo(18.5);
        assertThat(event.payload().currentUnits()).containsEntry("temperature_2m", "°C");
    }

    @Test
    void mapsForecastWithRequiredRunTimeAndHourlyData() {
        Province province = province();
        OpenMeteoResponse response = responseWithHourly();
        Instant runTime = Instant.parse("2026-12-11T06:00:00Z");
        UUID requestId = UUID.randomUUID();

        ForecastWeatherEvent event = mapper.toForecastEvent(province, response, runTime, requestId);

        assertThat(event.eventType()).isEqualTo("weather.forecast.created");
        assertThat(event.requestId()).isEqualTo(requestId);
        assertThat(event.runInitialisationTime()).isEqualTo(runTime);
        assertThat(event.payload().province().plateCode()).isEqualTo(6);
        assertThat(event.payload().hourlyForecast()).hasSize(1);
        assertThat(event.payload().hourlyForecast().get(0).temperature2m()).isEqualTo(17.0);
        assertThat(event.payload().hourlyUnits()).containsEntry("temperature_2m", "°C");
    }

    @Test
    void rejectsForecastWithoutRunTime() {
        assertThatThrownBy(() -> mapper.toForecastEvent(province(), responseWithHourly(), null, UUID.randomUUID()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("run initialisation time");
    }

    @Test
    void rejectsForecastWithoutRequestId() {
        assertThatThrownBy(() -> mapper.toForecastEvent(
                province(), responseWithHourly(), Instant.parse("2026-12-11T06:00:00Z"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("request ID");
    }

    private Province province() {
        Province province = new Province();
        province.setPlateCode(6);
        province.setName("Ankara");
        province.setLatitude(39.9);
        province.setLongitude(32.8);
        return province;
    }

    private OpenMeteoResponse responseWithCurrent() {
        OpenMeteoResponse response = baseResponse();
        CurrentWeatherDto current = new CurrentWeatherDto();
        current.setTime("2026-12-11T09:00");
        current.setInterval(900);
        current.setTemperature2m(18.5);
        response.setCurrent(current);
        response.setCurrentUnits(Map.of("temperature_2m", "°C"));
        return response;
    }

    private OpenMeteoResponse responseWithHourly() {
        OpenMeteoResponse response = baseResponse();
        HourlyWeatherDto hourly = new HourlyWeatherDto();
        hourly.setTime(List.of("2026-12-11T10:00"));
        hourly.setTemperature2m(List.of(17.0));
        hourly.setRelativeHumidity2m(List.of(60.0));
        hourly.setApparentTemperature(List.of(16.0));
        hourly.setPrecipitation(List.of(0.0));
        hourly.setRain(List.of(0.0));
        hourly.setSnowfall(List.of(0.0));
        hourly.setWeatherCode(List.of(2));
        hourly.setCloudCover(List.of(20.0));
        hourly.setPressureMsl(List.of(1010.0));
        hourly.setWindSpeed10m(List.of(5.0));
        hourly.setWindDirection10m(List.of(180.0));
        hourly.setWindGusts10m(List.of(8.0));
        response.setHourly(hourly);
        response.setHourlyUnits(Map.of("temperature_2m", "°C"));
        return response;
    }

    private OpenMeteoResponse baseResponse() {
        OpenMeteoResponse response = new OpenMeteoResponse();
        response.setLatitude(39.9);
        response.setLongitude(32.8);
        response.setElevation(900.0);
        response.setGenerationtimeMs(1.2);
        response.setTimezone("Europe/Istanbul");
        response.setTimezoneAbbreviation("GMT+3");
        response.setUtcOffsetSeconds(10800);
        return response;
    }
}
