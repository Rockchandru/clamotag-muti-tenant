package com.tamsen.rfidreport.exception;
public class RegistrationNotFoundException extends RuntimeException {
    public RegistrationNotFoundException(String m) { super(m); }
    public RegistrationNotFoundException(Long id)  { super("Registration not found with id: " + id); }
}
