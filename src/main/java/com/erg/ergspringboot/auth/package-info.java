@org.springframework.modulith.ApplicationModule(
        displayName = "Auth",
        allowedDependencies = {"audit", "lms :: persistence", "users", "users :: persistence"})
package com.erg.ergspringboot.auth;
