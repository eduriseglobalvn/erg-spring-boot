package com.erg.ergspringboot.lms.internal.core;

import com.erg.ergspringboot.lms.LmsReadCacheInvalidator;
import com.erg.ergspringboot.lms.persistence.Student;
import com.erg.ergspringboot.lms.persistence.StudentRepository;
import com.erg.ergspringboot.platform.security.EffectiveGrants;
import com.erg.ergspringboot.platform.security.UserAccessContext;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import com.erg.ergspringboot.users.persistence.auth.AuthSession;
import com.erg.ergspringboot.users.persistence.auth.AuthSessionRepository;
import com.erg.ergspringboot.users.persistence.authorization.UserRoleAssignmentRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The login side of "Tạm ngưng": a suspended student cannot sign in and every open session ends; coming back opens the
 * same login again with the same password. Runs in the caller's transaction.
 */
@Component
class StudentLoginSuspension {
    static final String INACTIVE = "INACTIVE";
    private static final Set<String> OPEN = Set.of("ACTIVE", "ENROLLED", "AT_RISK");

    private final StudentRepository students;
    private final UserRepository users;
    private EffectiveGrants grants;
    private final AuthSessionRepository sessions;
    private final ClassAssignmentBackfill backfill;
    private final LmsReadCacheInvalidator caches;

    StudentLoginSuspension(StudentRepository students, UserRepository users, UserRoleAssignmentRepository assignments,
            AuthSessionRepository sessions, ClassAssignmentBackfill backfill,
            LmsReadCacheInvalidator caches) {
        this.students = students;
        this.users = users;
        this.grants = new EffectiveGrants(assignments);
        this.sessions = sessions;
        this.backfill = backfill;
        this.caches = caches;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEffectiveGrants(EffectiveGrants grants) {
        this.grants = grants;
    }

    /** Call after the new status is set: suspending closes the login, coming back opens it and grants work given meanwhile. */
    void statusChanged(UserAccessContext access, Student student, String previousStatus) {
        if (previousStatus == null || previousStatus.equalsIgnoreCase(student.getStatus())) return;
        caches.evictAfterCommit(access.tenantId(), LmsReadCacheInvalidator.ASSIGNMENT_READ_CACHES); // recipient lists and counts
        if (INACTIVE.equalsIgnoreCase(student.getStatus())) {
            suspend(access, student);
        } else if (open(student.getStatus()) && !open(previousStatus)) {
            resume(access, student);
            backfill.grantOpenClassAssignments(student);
        }
    }

    private static boolean open(String status) {
        return status != null && OPEN.contains(status.toUpperCase(Locale.ROOT));
    }

    private void suspend(UserAccessContext access, Student student) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        studentLogin(access, student, now).ifPresent(user -> {
            // A login shared with an open record at another school (a transfer) stays usable there.
            boolean usedElsewhere = students.findByTenantIdAndAuthUserId(access.tenantId(), user.getId()).stream()
                    .anyMatch(other -> !other.getId().equals(student.getId()) && open(other.getStatus()));
            if (usedElsewhere || !"ACTIVE".equalsIgnoreCase(user.getStatus())) return;
            user.setStatus(INACTIVE);
            users.save(user);
            List<AuthSession> active = sessions.findByUserIdAndTenantIdAndRevokedAtIsNull(user.getId(), access.tenantId());
            active.forEach(session -> { session.setRevokedAt(now); session.setRevokedReason("status_changed_inactive"); });
            if (!active.isEmpty()) sessions.saveAll(active);
        });
    }

    /** Opens an INACTIVE login only: one an admin blocked or banned stays closed. */
    private void resume(UserAccessContext access, Student student) {
        studentLogin(access, student, OffsetDateTime.now(ZoneOffset.UTC))
                .filter(user -> INACTIVE.equalsIgnoreCase(user.getStatus()))
                .ifPresent(user -> { user.setStatus("ACTIVE"); users.save(user); });
    }

    /** Never touches a staff login that happens to be linked to a student record. */
    private Optional<User> studentLogin(UserAccessContext access, Student student, OffsetDateTime now) {
        if (student.getAuthUserId() == null) return Optional.empty();
        return users.findByIdAndTenantId(student.getAuthUserId(), access.tenantId())
                .filter(user -> grants.isStudentOnly(user, now));
    }
}
