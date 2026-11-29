package com.geopslabs.geops.notification.infrastructure.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CorrelationIdRecordInterceptorTest {
    private static final String KEY = "correlationId";

    private final CorrelationIdRecordInterceptor interceptor = new CorrelationIdRecordInterceptor(new ObjectMapper());
    @SuppressWarnings("unchecked")
    private final Consumer<Object, Object> consumer = mock(Consumer.class);

    @AfterEach
    void clearTheMdc() {
        MDC.clear();
    }

    @Test
    void keepsTheCorrelationIdOfTheEnvelopeWhileTheRecordIsHandledAndClearsItAfterwards() {
        var record = record("{\"eventId\":\"e1\",\"eventType\":\"ReportOpened\",\"correlationId\":\"req-42.a_b\"}");

        assertThat(interceptor.intercept(record, consumer)).isSameAs(record);
        assertThat(MDC.get(KEY)).isEqualTo("req-42.a_b");

        interceptor.afterRecord(record, consumer);
        assertThat(MDC.get(KEY)).isNull();
    }

    @Test
    void leavesTheMdcEmptyWhenTheRecordIsUnreadableOrTheIdIsUnsafe() {
        for (var value : new String[]{"{not json", "{\"eventType\":\"ReportOpened\"}",
                "{\"correlationId\":\"a b\nforged line\"}", "{\"correlationId\":42}",
                "{\"correlationId\":\"" + "x".repeat(101) + "\"}"}) {
            var record = record(value);

            assertThat(interceptor.intercept(record, consumer)).isSameAs(record);
            assertThat(MDC.get(KEY)).as(value).isNull();
        }
    }

    @Test
    void ignoresARecordWhoseValueIsNotText() {
        interceptor.intercept(new ConsumerRecord<>("catalog.events", 0, 0L, "key", (Object) 42), consumer);

        assertThat(MDC.get(KEY)).isNull();
    }

    private static ConsumerRecord<Object, Object> record(String value) {
        return new ConsumerRecord<>("reservation.events", 0, 0L, "key", value);
    }
}
