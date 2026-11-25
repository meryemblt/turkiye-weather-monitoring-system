
package com.example.weathercollector.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public class CurrentWeatherDto {

    private String time;
    private Integer interval;

    @JsonProperty("temperature_2m")
    private Double temperature2m;

    @JsonProperty("relative_humidity_2m")
    private Double relativeHumidity2m;

    @JsonProperty("apparent_temperature")
    private Double apparentTemperature;

    private Double precipitation;
    private Double rain;
    private Double snowfall;

    @JsonProperty("weather_code")
    private Integer weatherCode;

    @JsonProperty("cloud_cover")
    private Double cloudCover;

    @JsonProperty("pressure_msl")
    private Double pressureMsl;

    @JsonProperty("wind_speed_10m")
    private Double windSpeed10m;

    @JsonProperty("wind_direction_10m")
    private Double windDirection10m;

    @JsonProperty("wind_gusts_10m")
    private Double windGusts10m;

    public CurrentWeatherDto() {
    }

    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    public Integer getInterval() {
        return interval;
    }

    public void setInterval(Integer interval) {
        this.interval = interval;
    }

    public Double getTemperature2m() {
        return temperature2m;
    }

    public void setTemperature2m(Double temperature2m) {
        this.temperature2m = temperature2m;
    }

    public Double getRelativeHumidity2m() {
        return relativeHumidity2m;
    }

    public void setRelativeHumidity2m(Double relativeHumidity2m) {
        this.relativeHumidity2m = relativeHumidity2m;
    }

    public Double getApparentTemperature() {
        return apparentTemperature;
    }

    public void setApparentTemperature(Double apparentTemperature) {
        this.apparentTemperature = apparentTemperature;
    }

    public Double getPrecipitation() {
        return precipitation;
    }

    public void setPrecipitation(Double precipitation) {
        this.precipitation = precipitation;
    }

    public Double getRain() {
        return rain;
    }

    public void setRain(Double rain) {
        this.rain = rain;
    }

    public Double getSnowfall() {
        return snowfall;
    }

    public void setSnowfall(Double snowfall) {
        this.snowfall = snowfall;
    }

    public Integer getWeatherCode() {
        return weatherCode;
    }

    public void setWeatherCode(Integer weatherCode) {
        this.weatherCode = weatherCode;
    }

    public Double getCloudCover() {
        return cloudCover;
    }

    public void setCloudCover(Double cloudCover) {
        this.cloudCover = cloudCover;
    }

    public Double getPressureMsl() {
        return pressureMsl;
    }

    public void setPressureMsl(Double pressureMsl) {
        this.pressureMsl = pressureMsl;
    }

    public Double getWindSpeed10m() {
        return windSpeed10m;
    }

    public void setWindSpeed10m(Double windSpeed10m) {
        this.windSpeed10m = windSpeed10m;
    }

    public Double getWindDirection10m() {
        return windDirection10m;
    }

    public void setWindDirection10m(Double windDirection10m) {
        this.windDirection10m = windDirection10m;
    }

    public Double getWindGusts10m() {
        return windGusts10m;
    }

    public void setWindGusts10m(Double windGusts10m) {
        this.windGusts10m = windGusts10m;
    }
}
