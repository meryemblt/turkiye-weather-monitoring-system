
package com.example.weatherpersistence.service;

import com.example.weatherpersistence.dto.ModelRunDiscoveredEvent;
import com.example.weatherpersistence.repository.ModelRunIngestionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class ModelRunIngestionService {

    private final ModelRunIngestionRepository repository;

    public ModelRunIngestionService(ModelRunIngestionRepository repository) {

        this.repository = repository;
    }

    @Transactional
    public boolean registerDiscoveredRun(ModelRunDiscoveredEvent event) {

        // 1. Register the newly discovered model run.
        boolean registered = repository.registerRun(
                event.modelName(),
                event.runInitialisationTime(),
                event.availableAt(),
                event.safeToFetchAt());

        // 2. Ignore duplicate model runs.
        if (!registered) {
            return false;
        }

        // 3. Check whether the model data is available.
        if (event.safeToFetchAt().isAfter(Instant.now())) {
            repository.markWaitingForAvailability(
                    event.modelName(),
                    event.runInitialisationTime());
        }
        return true;
    }
}
