@org.springframework.modulith.ApplicationModule(
        displayName = "Organization",
        allowedDependencies = {"authorization", "lms :: authorization", "users", "users :: persistence"})
package com.erg.ergspringboot.organization;
