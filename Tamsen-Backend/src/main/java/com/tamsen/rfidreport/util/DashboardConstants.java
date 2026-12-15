package com.tamsen.rfidreport.util;

/**
 * DashboardConstants
 *
 * ALL_CLIENTS replaces the "ALL" magic string that was previously typed
 * directly in DashboardDailyRollupService / DashboardFastController /
 * DashboardDailyRollupScheduler. One constant, one place to change it.
 */
public final class DashboardConstants {

    /** Sentinel client_code used for the aggregate / super-admin row. */
    public static final String ALL_CLIENTS = "ALL";

    private DashboardConstants() {
    }
}