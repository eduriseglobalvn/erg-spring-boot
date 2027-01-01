package com.erg.ergspringboot.ams.internal;

/** The verified caller: tenant and grants come from the principal, never from request input. */
public record Actor(String tenantId, String userId, Rights rights) {

    /**
     * {@code costRead}: prices, book values, fees. {@code costEdit}: change them. {@code totals}: summed book values
     * (the money charts). {@code assetRead}: rows of single assets. {@code sheets}: the depreciation sheet links.
     */
    public record Rights(boolean costRead, boolean costEdit, boolean totals, boolean assetRead, boolean sheets) {}

    boolean costRead() {
        return rights.costRead();
    }

    boolean costEdit() {
        return rights.costEdit();
    }

    boolean totals() {
        return rights.totals();
    }
}
