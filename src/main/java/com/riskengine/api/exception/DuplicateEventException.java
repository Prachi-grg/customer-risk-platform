package com.riskengine.api.exception;

public class DuplicateEventException extends RuntimeException {
    public DuplicateEventException(String eventId) {
        super("Event already processed: " + eventId);
    }
}
