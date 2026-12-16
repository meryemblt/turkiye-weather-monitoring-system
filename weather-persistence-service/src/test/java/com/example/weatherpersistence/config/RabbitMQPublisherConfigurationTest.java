package com.example.weatherpersistence.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class RabbitMQPublisherConfigurationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private CachingConnectionFactory connectionFactory;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Test
    void enablesPublisherConfirmsReturnsAndMandatoryRouting() {
        assertThat(environment.getProperty("spring.rabbitmq.publisher-confirm-type"))
                .isEqualTo("correlated");
        assertThat(environment.getProperty("spring.rabbitmq.publisher-returns", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("spring.rabbitmq.template.mandatory", Boolean.class))
                .isTrue();

        assertThat(connectionFactory.isPublisherConfirms()).isTrue();
        assertThat(connectionFactory.isSimplePublisherConfirms()).isFalse();
        assertThat(connectionFactory.isPublisherReturns()).isTrue();
        assertThat(rabbitTemplate.isMandatoryFor(new Message(new byte[0], new MessageProperties())))
                .isTrue();
    }
}
