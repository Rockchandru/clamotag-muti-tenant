package com.tamsen.rfidreport.exception;
public class AssessmentNotFoundException extends RuntimeException {
    public AssessmentNotFoundException(String m) { super(m); }
    public AssessmentNotFoundException(Long id)  { super("Assessment not found with id: " + id); }
}
