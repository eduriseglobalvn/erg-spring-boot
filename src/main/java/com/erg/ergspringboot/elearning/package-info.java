@org.springframework.modulith.ApplicationModule(
        displayName = "ELEARNING",
        allowedDependencies = {"curriculum :: authorization", "lms", "lms :: persistence", "users", "users :: persistence"})
package com.erg.ergspringboot.elearning;
