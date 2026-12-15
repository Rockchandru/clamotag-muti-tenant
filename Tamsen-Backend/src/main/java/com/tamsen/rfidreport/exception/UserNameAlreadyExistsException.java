package com.tamsen.rfidreport.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class UserNameAlreadyExistsException extends RuntimeException{
    private final HttpStatus status;
    private final String errorCode;
    public UserNameAlreadyExistsException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }


}
