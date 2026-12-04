package com.example.weatherpersistence.model;

public enum ModelRunStatus {
    DISCOVERED,
    WAITING_FOR_AVAILABILITY,
    FETCHING,
    RETRY_WAIT,
    PERSISTED,
    FAILED
}