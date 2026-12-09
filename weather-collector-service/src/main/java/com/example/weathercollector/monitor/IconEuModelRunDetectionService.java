
package com.example.weathercollector.monitor;

import com.example.weathercollector.client.OpenMeteoClient;
import com.example.weathercollector.dto.IconEuMetadataDto;
import com.example.weathercollector.model.ModelRunCandidate;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class IconEuModelRunDetectionService {

    private final OpenMeteoClient openMeteoClient;
    private final ModelRunMonitor modelRunMonitor;

    public IconEuModelRunDetectionService(
            OpenMeteoClient openMeteoClient,
            ModelRunMonitor modelRunMonitor) {

        this.openMeteoClient = openMeteoClient;
        this.modelRunMonitor = modelRunMonitor;
    }

    public Optional<ModelRunCandidate> checkForNewRun(
            Instant lastDiscoveredRun) {

        // 1. Fetch ICON-EU metadata
        IconEuMetadataDto metadata = openMeteoClient.fetchIconEuMetadata();

        // 2. Check whether a new model run was discovered
        return modelRunMonitor.findNewRun(
                metadata,
                lastDiscoveredRun);
    }

    public Optional<ModelRunCandidate> checkForReadyRun(
            Instant lastProcessedRun,
            Instant now) {

        // 1. Fetch ICON-EU metadata
        IconEuMetadataDto metadata = openMeteoClient.fetchIconEuMetadata();

        // 2. Check whether a new model run is ready
        return modelRunMonitor.findReadyRun(
                metadata,
                lastProcessedRun,
                now);
    }
}
