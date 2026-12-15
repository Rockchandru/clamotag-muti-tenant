package com.tamsen.rfidreport.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;

@Getter
public class MandatoryFieldException extends RuntimeException{
    private final HttpStatus status;
    private final String errorCode;
    public MandatoryFieldException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

}