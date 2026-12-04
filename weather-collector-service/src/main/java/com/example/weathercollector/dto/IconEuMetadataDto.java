package com.example.weathercollector.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public class IconEuMetadataDto {

    @JsonProperty("last_run_initialisation_time")
    private Long lastRunInitialisationTime;

    @JsonProperty("last_run_modification_time")
    private Long lastRunModificationTime;

    @JsonProperty("last_run_availability_time")
    private Long lastRunAvailabilityTime;

    @JsonProperty("temporal_resolution_seconds")
    private Long temporalResolutionSeconds;

    @JsonProperty("update_interval_seconds")
    private Long updateIntervalSeconds;

    @JsonProperty("data_end_time")
    private Long dataEndTime;

    public Long getLastRunInitialisationTime() {
        return lastRunInitialisationTime;
    }

    public Long getLastRunModificationTime() {
        return lastRunModificationTime;
    }

    public Long getLastRunAvailabilityTime() {
        return lastRunAvailabilityTime;
    }

    public Long getTemporalResolutionSeconds() {
        return temporalResolutionSeconds;
    }

    public Long getUpdateIntervalSeconds() {
        return updateIntervalSeconds;
    }

    public Long getDataEndTime() {
        return dataEndTime;
    }

    public void setLastRunInitialisationTime(Long value) {
        this.lastRunInitialisationTime = value;
    }

    public void setLastRunModificationTime(Long value) {
        this.lastRunModificationTime = value;
    }

    public void setLastRunAvailabilityTime(Long value) {
        this.lastRunAvailabilityTime = value;
    }

    public void setTemporalResolutionSeconds(Long value) {
        this.temporalResolutionSeconds = value;
    }

    public void setUpdateIntervalSeconds(Long value) {
        this.updateIntervalSeconds = value;
    }

    public void setDataEndTime(Long value) {
        this.dataEndTime = value;
    }
}