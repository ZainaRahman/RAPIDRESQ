package com.rapidresq.common.exception;

import org.springframework.http.HttpStatus;


public class BusinessRuleException extends ApiException {

    public BusinessRuleException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }
}
