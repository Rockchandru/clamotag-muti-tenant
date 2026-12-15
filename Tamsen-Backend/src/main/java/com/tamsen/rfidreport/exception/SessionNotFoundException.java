package com.tamsen.rfidreport.exception;
public class SessionNotFoundException extends RuntimeException {
    public SessionNotFoundException(String m) { super(m); }
    public SessionNotFoundException(Long id)  { super("Session not found with id: " + id); }
}
