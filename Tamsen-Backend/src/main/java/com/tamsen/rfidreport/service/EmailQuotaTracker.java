package com.tamsen.rfidreport.service;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Service;

@Service
public class EmailQuotaTracker {

    private final AtomicInteger sentToday = new AtomicInteger(0);
    private final int dailyLimit = 100;
    private LocalDate lastResetDate = LocalDate.now();

    public void increment() {
        resetIfNeeded();
        sentToday.incrementAndGet();
    }

    public int getSentToday() {
        resetIfNeeded();
        return sentToday.get();
    }

    public String getStatus() {
        resetIfNeeded();
        return String.format("%d/%d emails sent today. Quota resets at midnight.", sentToday.get(), dailyLimit);
    }

    private void resetIfNeeded() {
        if (!LocalDate.now().equals(lastResetDate)) {
            sentToday.set(0);
            lastResetDate = LocalDate.now();
        }
    }
}
