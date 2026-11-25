
package com.example.weathercollector.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class HourlyWeatherDto {

    private List<String> time;

    @JsonProperty("temperature_2m")
    private List<Double> temperature2m;

    @JsonProperty("relative_humidity_2m")
    private List<Double> relativeHumidity2m;

    @JsonProperty("apparent_temperature")
    private List<Double> apparentTemperature;

    private List<Double> precipitation;
    private List<Double> rain;
    private List<Double> snowfall;

    @JsonProperty("weather_code")
    private List<Integer> weatherCode;

    @JsonProperty("cloud_cover")
    private List<Double> cloudCover;

    @JsonProperty("pressure_msl")
    private List<Double> pressureMsl;

    @JsonProperty("wind_speed_10m")
    private List<Double> windSpeed10m;

    @JsonProperty("wind_direction_10m")
    private List<Double> windDirection10m;

    @JsonProperty("wind_gusts_10m")
    private List<Double> windGusts10m;

    public HourlyWeatherDto() {
    }

    public List<String> getTime() {
        return time;
    }

    public void setTime(List<String> time) {
        this.time = time;
    }

    public List<Double> getTemperature2m() {
        return temperature2m;
    }

    public void setTemperature2m(List<Double> temperature2m) {
        this.temperature2m = temperature2m;
    }

    public List<Double> getRelativeHumidity2m() {
        return relativeHumidity2m;
    }

    public void setRelativeHumidity2m(List<Double> relativeHumidity2m) {
        this.relativeHumidity2m = relativeHumidity2m;
    }

    public List<Double> getApparentTemperature() {
        return apparentTemperature;
    }

    public void setApparentTemperature(List<Double> apparentTemperature) {
        this.apparentTemperature = apparentTemperature;
    }

    public List<Double> getPrecipitation() {
        return precipitation;
    }

    public void setPrecipitation(List<Double> precipitation) {
        this.precipitation = precipitation;
    }

    public List<Double> getRain() {
        return rain;
    }

    public void setRain(List<Double> rain) {
        this.rain = rain;
    }

    public List<Double> getSnowfall() {
        return snowfall;
    }

    public void setSnowfall(List<Double> snowfall) {
        this.snowfall = snowfall;
    }

    public List<Integer> getWeatherCode() {
        return weatherCode;
    }

    public void setWeatherCode(List<Integer> weatherCode) {
        this.weatherCode = weatherCode;
    }

    public List<Double> getCloudCover() {
        return cloudCover;
    }

    public void setCloudCover(List<Double> cloudCover) {
        this.cloudCover = cloudCover;
    }

    public List<Double> getPressureMsl() {
        return pressureMsl;
    }

    public void setPressureMsl(List<Double> pressureMsl) {
        this.pressureMsl = pressureMsl;
    }

    public List<Double> getWindSpeed10m() {
        return windSpeed10m;
    }

    public void setWindSpeed10m(List<Double> windSpeed10m) {
        this.windSpeed10m = windSpeed10m;
    }

    public List<Double> getWindDirection10m() {
        return windDirection10m;
    }

    public void setWindDirection10m(List<Double> windDirection10m) {
        this.windDirection10m = windDirection10m;
    }

    public List<Double> getWindGusts10m() {
        return windGusts10m;
    }

    public void setWindGusts10m(List<Double> windGusts10m) {
        this.windGusts10m = windGusts10m;
    }
}
