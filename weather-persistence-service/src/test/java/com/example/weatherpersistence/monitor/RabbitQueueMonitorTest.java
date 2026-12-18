package com.example.weatherpersistence.monitor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.concurrent.atomic.AtomicInteger;

@ExtendWith(OutputCaptureExtension.class)
class RabbitQueueMonitorTest {

    @Test
    void readsMessageAndConsumerCountsForActiveQueuesAndDeadLetterQueues() {
        AmqpAdmin amqpAdmin = mock(AmqpAdmin.class);
        when(amqpAdmin.getQueueInfo(anyString())).thenReturn(new QueueInformation("queue", 0, 1));
        RabbitQueueMonitor monitor = new RabbitQueueMonitor(amqpAdmin, 100, 0);

        monitor.monitorQueues();

        verify(amqpAdmin, times(10)).getQueueInfo(anyString());
    }

    @Test
    void warnsOnceForDlqAndLogsRecoveryAfterQueueDrains(CapturedOutput output) {
        AmqpAdmin amqpAdmin = mock(AmqpAdmin.class);
        AtomicInteger dlqPolls = new AtomicInteger();
        when(amqpAdmin.getQueueInfo(anyString())).thenAnswer(invocation -> {
            String queueName = invocation.getArgument(0);
            if ("weather.current.persistence.dlq".equals(queueName)) {
                long messages = dlqPolls.incrementAndGet() < 3 ? 2 : 0;
                return new QueueInformation(queueName, messages, 0);
            }
            return new QueueInformation(queueName, 0, 1);
        });
        RabbitQueueMonitor monitor = new RabbitQueueMonitor(amqpAdmin, 100, 0);

        monitor.monitorQueues();
        monitor.monitorQueues();
        monitor.monitorQueues();

        assertThat(output.getOut()).contains("Queue: weather.current.persistence.dlq, Messages: 2, Consumers: 0");
        assertThat(output.getOut()).contains("RabbitMQ queue recovered. Queue: weather.current.persistence.dlq, Messages: 0, Consumers: 0");
        assertThat(output.getOut()).contains("DLQ contains messages");
        assertThat(output.getOut().split("DLQ contains messages", -1)).hasSize(2);
    }

    @Test
    void alertsOnBacklogAndMessagesWithoutConsumersButNotEmptyQueues() {
        assertThat(RabbitQueueMonitor.alertReason(false, 101, 2, 0, 100))
                .isEqualTo("backlog threshold exceeded");
        assertThat(RabbitQueueMonitor.alertReason(false, 1, 0, 0, 100))
                .isEqualTo("messages waiting with no consumers");
        assertThat(RabbitQueueMonitor.alertReason(false, 0, 0, 0, 100)).isNull();
        assertThat(RabbitQueueMonitor.alertReason(true, 1, 0, 0, 100))
                .isEqualTo("DLQ contains messages");
    }
}
