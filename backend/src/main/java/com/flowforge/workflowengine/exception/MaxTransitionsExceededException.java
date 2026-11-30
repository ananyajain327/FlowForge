package com.flowforge.workflowengine.exception;

public class MaxTransitionsExceededException extends RuntimeException {

    public MaxTransitionsExceededException(String message) {
        super(message);
    }
}
