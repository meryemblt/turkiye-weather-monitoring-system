package com.example.weathercollector.messaging.config;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.config.StatelessRetryOperationsInterceptor;
import org.springframework.amqp.listener.ListenerExecutionFailedException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RabbitMQListenerConfigurationTest {

    @Test
    void configuresBoundedRetriesAndRejectsWithoutRequeue() throws IOException {
        Properties properties = loadReaderProperties();

        assertThat(properties.getProperty("spring.rabbitmq.listener.type")).isEqualTo("simple");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.acknowledge-mode"))
                .isEqualTo("auto");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.enabled"))
                .isEqualTo("true");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.max-retries"))
                .isEqualTo("3");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.initial-interval"))
                .isEqualTo("1s");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.multiplier"))
                .isEqualTo("2");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.max-interval"))
                .isEqualTo("5s");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.retry.stateless"))
                .isEqualTo("true");
        assertThat(properties.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected"))
                .isEqualTo("false");

        contextRunner(properties).run(context -> {
            RabbitProperties rabbitProperties = Binder.get(context.getEnvironment())
                    .bind("spring.rabbitmq", RabbitProperties.class)
                    .get();
            assertThat(rabbitProperties.getListener().getSimple().getDefaultRequeueRejected())
                    .isFalse();
            assertThat(rabbitProperties.getListener().getSimple().getRetry().isEnabled()).isTrue();
            assertThat(rabbitProperties.getListener().getSimple().getRetry().isStateless()).isTrue();

            SimpleRabbitListenerContainerFactory factory = context.getBean(
                    "rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            assertThat(factory.getAdviceChain())
                    .hasSize(1)
                    .allMatch(StatelessRetryOperationsInterceptor.class::isInstance);
            Boolean defaultRequeueRejected = ReflectionTestUtils.invokeMethod(
                    factory, "getDefaultRequeueRejected");
            assertThat(defaultRequeueRejected).isFalse();
        });
    }

    @Test
    void exhaustedRetriesRejectMessageWithoutRequeue() throws IOException {
        Properties properties = loadReaderProperties();
        properties.setProperty("spring.rabbitmq.listener.simple.retry.initial-interval", "1ms");
        properties.setProperty("spring.rabbitmq.listener.simple.retry.multiplier", "1");
        properties.setProperty("spring.rabbitmq.listener.simple.retry.max-interval", "1ms");

        contextRunner(properties).run(context -> {
            SimpleRabbitListenerContainerFactory factory = context.getBean(
                    "rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            MethodInterceptor retryInterceptor =
                    (MethodInterceptor) factory.getAdviceChain()[0];

            Message message = new Message(new byte[0], new MessageProperties());
            MethodInvocation invocation = mock(MethodInvocation.class);
            when(invocation.getArguments()).thenReturn(new Object[]{message});
            AtomicInteger attempts = new AtomicInteger();
            when(invocation.proceed()).thenAnswer(ignored -> {
                attempts.incrementAndGet();
                throw new IllegalStateException("Model run fetch failed");
            });

            Throwable thrown = catchThrowable(() -> retryInterceptor.invoke(invocation));

            assertThat(attempts).hasValue(4);
            assertThat(thrown)
                    .isInstanceOf(ListenerExecutionFailedException.class)
                    .hasMessageContaining("Retry Policy Exhausted")
                    .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);
        });
    }

    private ApplicationContextRunner contextRunner(Properties properties) {
        String[] propertyValues = properties.stringPropertyNames().stream()
                .filter(name -> name.startsWith("spring.rabbitmq.listener."))
                .sorted()
                .map(name -> name + "=" + properties.getProperty(name))
                .toArray(String[]::new);

        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class))
                .withPropertyValues(propertyValues);
    }

    private Properties loadReaderProperties() throws IOException {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
    }
}
