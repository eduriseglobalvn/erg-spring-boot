package com.erg.ergspringboot.lms.internal.monitoring;

import com.erg.ergspringboot.lms.internal.monitoring.TrainingMonitorDtos.TrainingMonitor;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** Same right and same school scope as the school list: it shows student names, so a teacher account never gets it. */
@Controller
public class TrainingMonitorGraphQlController {

    private final TrainingMonitorUseCase monitor;
    private final GraphQlAccessSupport access;

    TrainingMonitorGraphQlController(TrainingMonitorUseCase monitor, GraphQlAccessSupport access) {
        this.monitor = monitor;
        this.access = access;
    }

    @SchemaMapping(typeName = "LmsQuery", field = "trainingMonitor")
    public TrainingMonitor trainingMonitor(@Argument String schoolId, @Argument Integer weeks) {
        ErgPrincipal principal = access.currentPrincipal();
        access.assertPermission(principal, "lms.school.read", "lms.school.update", "lms.manage", "*");
        if (schoolId != null) access.assertEducationUnitScope(principal, schoolId);
        return monitor.monitor(access.verifiedTenantId(principal, null), schoolId, weeks, access.restrictedEducationUnitIds(principal));
    }
}
