package com.tamsen.rfidreport.config;

/** Effective tenant data scope for one authenticated request. */
public record TenantScope(Type type, String clientCode, Long tenantId) {
    public enum Type { GLOBAL, CLIENT }

    public static TenantScope global() {
        return new TenantScope(Type.GLOBAL, null, null);
    }

    public static TenantScope client(String clientCode, Long tenantId) {
        return new TenantScope(Type.CLIENT, clientCode, tenantId);
    }

    public boolean isGlobal() {
        return type == Type.GLOBAL;
    }
}
