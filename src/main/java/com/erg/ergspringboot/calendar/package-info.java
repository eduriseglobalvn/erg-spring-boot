@org.springframework.modulith.ApplicationModule(
        displayName = "Calendar",
        allowedDependencies = {"audit", "curriculum :: persistence", "lms", "lms :: persistence", "users", "users :: persistence"})
package com.erg.ergspringboot.calendar;
