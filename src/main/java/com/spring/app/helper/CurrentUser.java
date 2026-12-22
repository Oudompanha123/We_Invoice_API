package com.spring.app.helper;

import com.spring.app.enums.RoleName;
import com.spring.app.exception.BusinessException;

/** The signed-in web UI user, from the JWT. */
public record CurrentUser(Long userId, boolean sysAdmin) {

    public static CurrentUser get() {
        Long userId = AuthHelper.getUserId();
        if (userId == null) {
            throw BusinessException.unauthorized("Authentication required");
        }
        return new CurrentUser(userId, AuthHelper.hasRole(RoleName.SYS_ADMIN));
    }

    public void requireSysAdmin() {
        if (!sysAdmin) {
            throw BusinessException.forbidden("Only a system administrator can do this");
        }
    }
}
