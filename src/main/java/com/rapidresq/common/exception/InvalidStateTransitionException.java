package com.rapidresq.common.exception;

public class InvalidStateTransitionException extends BusinessRuleException {

    public InvalidStateTransitionException(Enum<?> from, Enum<?> to) {
        super("INVALID_STATUS_TRANSITION", "Cannot change status from " + from + " to " + to);
    }
}
