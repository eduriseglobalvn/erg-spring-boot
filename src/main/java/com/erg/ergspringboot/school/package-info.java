@org.springframework.modulith.ApplicationModule(
        displayName = "School",
        allowedDependencies = {"organization", "lcms :: persistence", "lms :: persistence", "users", "users :: persistence", "curriculum :: persistence"})
package com.erg.ergspringboot.school;
