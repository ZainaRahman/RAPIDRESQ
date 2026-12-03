package com.rapidresq.common.exception;

import org.springframework.http.HttpStatus;


public class RoleMismatchException extends ApiException {

    public RoleMismatchException(String actualRoleLabel) {
        super(HttpStatus.FORBIDDEN, "ROLE_MISMATCH",
                "This account is registered as " + actualRoleLabel + ". Select \"" + actualRoleLabel
                        + "\" to sign in.");
    }
}
