package com.spring.app.payload.bo;

/** Password rule shared with the web UI (validators/erp-system.schema.ts strongPasswordRegex). */
public final class PasswordRules {
    public static final String STRONG = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^a-zA-Z0-9]).{8,}$";

    private PasswordRules() {
    }
}
