@org.springframework.modulith.ApplicationModule(
        displayName = "LMS",
        allowedDependencies = {
            "curriculum",
            "curriculum :: persistence",
            "lcms :: persistence",
            "lcms :: quiz-authoring",
            "lcms :: quiz-publish",
            "learningcontent :: library",
            "reporting",
            "users",
            "users :: persistence"
        })
package com.erg.ergspringboot.lms;
