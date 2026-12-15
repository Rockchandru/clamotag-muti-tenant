package com.tamsen.rfidreport.aspect;

import com.tamsen.rfidreport.exception.CustomMessageException;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class InternalOnlyAspect {

    @Before("@annotation(com.tamsen.rfidreport.annotation.InternalOnly)")
    public void checkInternalOnlyAccess(JoinPoint joinPoint) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        boolean isThirdParty = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_API_DATA:READ"));

        if (isThirdParty) {
            throw new CustomMessageException(
                    HttpStatus.FORBIDDEN,
                    "ACC-404      ",
                    "Third-party clients are not allowed to access this endpoint"
            );
        }
    }
}