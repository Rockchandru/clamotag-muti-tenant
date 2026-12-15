package com.tamsen.rfidreport.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class PermissionNotFoundException extends RuntimeException{

    private final HttpStatus status;
    private final String errorCode;
    public PermissionNotFoundException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

}
