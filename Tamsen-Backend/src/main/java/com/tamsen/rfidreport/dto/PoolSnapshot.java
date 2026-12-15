package com.tamsen.rfidreport.dto;

import java.time.Instant;

public class PoolSnapshot {


    private final int activeConnections;
    private final int idleConnections;
    private final int totalConnections;
    private final int threadsAwaitingConnection;
    private final int maxPoolSize;
    private final double usagePercent;
    private final Instant capturedAt;

    public PoolSnapshot(int activeConnections, int idleConnections,
                        int totalConnections, int threadsAwaitingConnection,
                        int maxPoolSize, double usagePercent) {
        this.activeConnections         = activeConnections;
        this.idleConnections           = idleConnections;
        this.totalConnections          = totalConnections;
        this.threadsAwaitingConnection = threadsAwaitingConnection;
        this.maxPoolSize               = maxPoolSize;
        this.usagePercent              = usagePercent;
        this.capturedAt                = Instant.now();
    }

    public int getActiveConnections()          {
        return activeConnections; }
    public int getIdleConnections()            {
        return idleConnections; }
    public int getTotalConnections()           {
        return totalConnections; }
    public int getThreadsAwaitingConnection()  {
        return threadsAwaitingConnection; }
    public int getMaxPoolSize()                {
        return maxPoolSize; }
    public double getUsagePercent()            {
        return usagePercent; }
    public Instant getCapturedAt()             {
        return capturedAt; }

    public boolean isOverloaded(double thresholdPct) {
        return usagePercent >= thresholdPct;
    }

    @Override
    public String toString() {
        return String.format(
                "PoolSnapshot{active=%d, idle=%d, total=%d, waiting=%d, max=%d, usage=%.1f%%, at=%s}",
                activeConnections, idleConnections, totalConnections,
                threadsAwaitingConnection, maxPoolSize, usagePercent, capturedAt);
    }

}
