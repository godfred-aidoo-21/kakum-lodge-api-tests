package com.kakum.lodge.tests.support.request;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Base for request-body builders.
 *
 * <p>A body is a map rather than a typed object, so that tests can also send what a typed
 * object cannot: a field left out entirely, a field set to {@code null}, or a value of the
 * wrong type. Field order is kept, so the JSON comes out in the order fields were set.
 *
 * @param <B> the concrete builder, so that chained calls keep their type
 */
public abstract class RequestBody<B extends RequestBody<B>> {

    private final Map<String, Object> fields = new LinkedHashMap<>();

    /** Sets a field to any value, including {@code null} or a value of the wrong type. */
    public B with(String field, Object value) {
        fields.put(Objects.requireNonNull(field, "field"), value);
        return self();
    }

    /** Leaves a field out of the body entirely. */
    public B without(String field) {
        fields.remove(field);
        return self();
    }

    /** An unmodifiable snapshot of the body; the builder can still be changed afterwards. */
    public Map<String, Object> build() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }

    protected abstract B self();
}
