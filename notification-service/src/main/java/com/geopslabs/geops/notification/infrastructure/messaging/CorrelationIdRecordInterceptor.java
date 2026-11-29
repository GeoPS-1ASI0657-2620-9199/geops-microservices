package com.geopslabs.geops.notification.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geopslabs.geops.notification.infrastructure.web.CorrelationIdFilter;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Puts the correlationId of the event envelope in the MDC while a listener handles the record, so the logs of
 * Notification carry the same identifier as the service that published the event. A record that cannot be read, or
 * an identifier with characters that are not safe to log, leaves the MDC empty and the listener decides as before.
 */
@Component
public class CorrelationIdRecordInterceptor implements RecordInterceptor<Object, Object> {
    private static final Pattern USABLE = Pattern.compile("[A-Za-z0-9._-]{1,100}");
    private static final String FIELD = "correlationId";

    private final ObjectMapper objectMapper;

    public CorrelationIdRecordInterceptor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public ConsumerRecord<Object, Object> intercept(ConsumerRecord<Object, Object> record,
                                                    Consumer<Object, Object> consumer) {
        correlationIdOf(record).ifPresent(id -> MDC.put(CorrelationIdFilter.MDC_KEY, id));
        return record;
    }

    @Override
    public void afterRecord(ConsumerRecord<Object, Object> record, Consumer<Object, Object> consumer) {
        MDC.remove(CorrelationIdFilter.MDC_KEY);
    }

    private Optional<String> correlationIdOf(ConsumerRecord<Object, Object> record) {
        if (!(record.value() instanceof String value)) {
            return Optional.empty();
        }
        try {
            var node = objectMapper.readTree(value).path(FIELD);
            return node.isTextual() && USABLE.matcher(node.asText()).matches()
                    ? Optional.of(node.asText()) : Optional.empty();
        } catch (JsonProcessingException error) {
            return Optional.empty();
        }
    }
}
