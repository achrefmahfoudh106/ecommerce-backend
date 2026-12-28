package com.ecommerce.backend.exception;

public class InvalidRequestException extends RuntimeException {

    private final ErrorCode code;

    public InvalidRequestException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
