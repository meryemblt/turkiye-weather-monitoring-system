
package com.example.weathercollector.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public class OpenMeteoResponse {

    private Double latitude;
    private Double longitude;
    private Double elevation;

    @JsonProperty("generationtime_ms")
    private Double generationtimeMs;

    @JsonProperty("utc_offset_seconds")
    private Integer utcOffsetSeconds;

    private String timezone;

    @JsonProperty("timezone_abbreviation")
    private String timezoneAbbreviation;

    private CurrentWeatherDto current;

    @JsonProperty("current_units")
    private Map<String, String> currentUnits;

    private HourlyWeatherDto hourly;

    @JsonProperty("hourly_units")
    private Map<String, String> hourlyUnits;

    public OpenMeteoResponse() {
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public Double getElevation() {
        return elevation;
    }

    public void setElevation(Double elevation) {
        this.elevation = elevation;
    }

    public Double getGenerationtimeMs() {
        return generationtimeMs;
    }

    public void setGenerationtimeMs(Double generationtimeMs) {
        this.generationtimeMs = generationtimeMs;
    }

    public Integer getUtcOffsetSeconds() {
        return utcOffsetSeconds;
    }

    public void setUtcOffsetSeconds(Integer utcOffsetSeconds) {
        this.utcOffsetSeconds = utcOffsetSeconds;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getTimezoneAbbreviation() {
        return timezoneAbbreviation;
    }

    public void setTimezoneAbbreviation(String timezoneAbbreviation) {
        this.timezoneAbbreviation = timezoneAbbreviation;
    }

    public CurrentWeatherDto getCurrent() {
        return current;
    }

    public void setCurrent(CurrentWeatherDto current) {
        this.current = current;
    }

    public Map<String, String> getCurrentUnits() {
        return currentUnits;
    }

    public void setCurrentUnits(Map<String, String> currentUnits) {
        this.currentUnits = currentUnits;
    }

    public HourlyWeatherDto getHourly() {
        return hourly;
    }

    public void setHourly(HourlyWeatherDto hourly) {
        this.hourly = hourly;
    }

    public Map<String, String> getHourlyUnits() {
        return hourlyUnits;
    }

    public void setHourlyUnits(Map<String, String> hourlyUnits) {
        this.hourlyUnits = hourlyUnits;
    }
}
