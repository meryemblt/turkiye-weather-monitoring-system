package com.example.weatherpersistence.monitor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class RabbitQueueMonitor {

    private static final Logger log = LoggerFactory.getLogger(RabbitQueueMonitor.class);

    private static final List<MonitoredQueue> QUEUES = List.of(
            new MonitoredQueue("weather.current.persistence.queue", false),
            new MonitoredQueue("weather.current.persistence.dlq", true),
            new MonitoredQueue("weather.forecast.persistence.queue", false),
            new MonitoredQueue("weather.forecast.persistence.dlq", true),
            new MonitoredQueue("model.run.ingestion.queue", false),
            new MonitoredQueue("model.run.ingestion.dlq", true),
            new MonitoredQueue("model.run.fetch.queue", false),
            new MonitoredQueue("model.run.fetch.dlq", true),
            new MonitoredQueue("model.run.fetch.error.queue", false),
            new MonitoredQueue("model.run.fetch.error.dlq", true));

    private final AmqpAdmin amqpAdmin;
    private final long backlogThreshold;
    private final long deadLetterThreshold;
    private final Map<String, String> activeAlerts = new HashMap<>();

    public RabbitQueueMonitor(
            AmqpAdmin amqpAdmin,
            @Value("${weather.rabbitmq.monitor.backlog-threshold:1000}") long backlogThreshold,
            @Value("${weather.rabbitmq.monitor.dead-letter-threshold:0}") long deadLetterThreshold) {
        this.amqpAdmin = amqpAdmin;
        this.backlogThreshold = backlogThreshold;
        this.deadLetterThreshold = deadLetterThreshold;
    }

    @Scheduled(
            fixedDelayString = "${weather.rabbitmq.monitor.interval-ms:60000}",
            initialDelayString = "${weather.rabbitmq.monitor.initial-delay-ms:30000}")
    public void monitorQueues() {
        for (MonitoredQueue monitoredQueue : QUEUES) {
            inspect(monitoredQueue);
        }
    }

    private void inspect(MonitoredQueue monitoredQueue) {
        String queueName = monitoredQueue.name();
        try {
            QueueInformation information = amqpAdmin.getQueueInfo(queueName);
            if (information == null) {
                updateAlert(queueName, "unavailable", "RabbitMQ queue monitoring could not read queue. "
                        + "Queue: {}, Messages: {}, Consumers: {}", queueName, -1, -1);
                return;
            }

            long messages = information.getMessageCount();
            int consumers = information.getConsumerCount();
            String alert = alertReason(monitoredQueue.deadLetter(), messages, consumers,
                    deadLetterThreshold, backlogThreshold);
            if (alert == null) {
                clearAlert(queueName, messages, consumers);
            } else {
                updateAlert(queueName, alert,
                        "RabbitMQ queue alert ({}). Queue: {}, Messages: {}, Consumers: {}",
                        alert, queueName, messages, consumers);
            }
        } catch (RuntimeException exception) {
            updateAlert(queueName, "unavailable", "RabbitMQ queue monitoring failed. "
                    + "Queue: {}, Messages: {}, Consumers: {}", queueName, -1, -1, exception);
        }
    }

    static String alertReason(boolean deadLetterQueue, long messages, int consumers,
                              long deadLetterThreshold, long backlogThreshold) {
        if (deadLetterQueue && messages > deadLetterThreshold) {
            return "DLQ contains messages";
        }
        if (!deadLetterQueue && messages > backlogThreshold) {
            return "backlog threshold exceeded";
        }
        if (!deadLetterQueue && messages > 0 && consumers == 0) {
            return "messages waiting with no consumers";
        }
        return null;
    }

    private void updateAlert(String queueName, String alertKey, String message, Object... args) {
        String previous = activeAlerts.put(queueName, alertKey);
        if (!alertKey.equals(previous)) {
            log.warn(message, args);
        }
    }

    private void clearAlert(String queueName, long messages, int consumers) {
        if (activeAlerts.remove(queueName) != null) {
            log.info("RabbitMQ queue recovered. Queue: {}, Messages: {}, Consumers: {}",
                    queueName, messages, consumers);
        }
    }

    private record MonitoredQueue(String name, boolean deadLetter) {
    }
}
