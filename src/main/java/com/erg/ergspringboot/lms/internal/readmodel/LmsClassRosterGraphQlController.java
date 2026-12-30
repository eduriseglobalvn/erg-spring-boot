package com.erg.ergspringboot.lms.internal.readmodel;

import com.erg.ergspringboot.common.response.lms.LmsClassWorkspaceResponses.ClassRosterResponse;
import com.erg.ergspringboot.exception.BadRequestException;
import com.erg.ergspringboot.lms.authorization.LmsClassRead;
import com.erg.ergspringboot.lms.persistence.Classroom;
import com.erg.ergspringboot.platform.graphql.GraphQlAccessSupport;
import com.erg.ergspringboot.platform.security.ErgPrincipal;
import java.util.List;
import java.util.Objects;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** The student lists of several classes at once, each class checked like the class workspace checks its one. */
@Controller
public class LmsClassRosterGraphQlController {

    static final int MAX_CLASSES = 100;

    private final LmsClassRosterReadUseCase rosters;
    private final GraphQlAccessSupport accessSupport;

    LmsClassRosterGraphQlController(LmsClassRosterReadUseCase rosters, GraphQlAccessSupport accessSupport) {
        this.rosters = rosters;
        this.accessSupport = accessSupport;
    }

    @SchemaMapping(typeName = "LmsQuery", field = "classRosters")
    @LmsClassRead
    public List<ClassRosterResponse> classRosters(@Argument List<String> classIds, @Argument Boolean includeProgress) {
        ErgPrincipal principal = accessSupport.currentPrincipal();
        accessSupport.assertPermission(principal, "lms.class.read", "lms.manage", "*");
        String tenantId = accessSupport.verifiedTenantId(principal, null);
        List<String> ids = classIds.stream().filter(Objects::nonNull).map(String::trim).filter(id -> !id.isEmpty()).distinct().toList();
        if (ids.size() > MAX_CLASSES) throw new BadRequestException("At most " + MAX_CLASSES + " classes per request.");
        if (ids.isEmpty()) return List.of();
        // Scope is checked against each class's real school; an id of no class is left out.
        List<Classroom> classes = rosters.classes(tenantId, ids);
        classes.forEach(classroom -> accessSupport.assertClassScope(principal, classroom.getId(), classroom.getSchoolId()));
        return rosters.rosters(tenantId, classes, Boolean.TRUE.equals(includeProgress),
                accessSupport.isAllowed(principal, "lms.grade.read", "lms.manage", "*"));
    }
}
