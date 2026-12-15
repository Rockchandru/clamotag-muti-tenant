package com.tamsen.rfidreport.exception;
public class CertificateGenerationException extends RuntimeException {
    public CertificateGenerationException(String m) { super(m); }
    public CertificateGenerationException(String m, Throwable cause) { super(m, cause); }
}
