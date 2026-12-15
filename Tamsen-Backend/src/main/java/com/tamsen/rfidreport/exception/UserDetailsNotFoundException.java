package com.tamsen.rfidreport.exception;

import lombok.Data;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class UserDetailsNotFoundException extends RuntimeException{
    private final HttpStatus status;
    private final String errorCode;
    public UserDetailsNotFoundException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }


}