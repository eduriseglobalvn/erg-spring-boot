package com.erg.ergspringboot.ams.internal;

/** The verified caller: tenant and grants come from the principal, never from request input. */
public record Actor(String tenantId, String userId, boolean finance) {}
