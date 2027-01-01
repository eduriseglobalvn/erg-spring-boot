package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.StaffRef;
import com.erg.ergspringboot.ams.persistence.AmsAsset;
import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserRepository;
import java.util.List;
import java.util.Locale;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The link between a machine and the staff account that holds or borrows it. The name stays on the asset as text (it is
 * what history and printed slips show); the account id beside it is what ties the machine to the person in the system.
 */
@Service
public class StaffDirectory {
    private static final int LIMIT = 20;

    /**
     * Active accounts of the tenant with at least one role that is not the student role, by the older role set or by
     * a running grant. Plain SQL: the account tables belong to the users module, and AMS only reads them.
     */
    private static final String SEARCH = """
            select u.id, coalesce(nullif(trim(u.full_name), ''), u.username, u.email), u.job_title
              from users u
             where u.tenant_id = :tenantId
               and (u.status is null or lower(u.status) = 'active')
               and (cast(:search as varchar) is null
                    or lower(coalesce(u.full_name, '')) like '%' || cast(:search as varchar) || '%'
                    or lower(coalesce(u.email, '')) like '%' || cast(:search as varchar) || '%')
               and (exists (select 1 from user_roles ur join roles r on r.id = ur.role_id
                             where ur.user_id = u.id and lower(r.name) <> 'student')
                    or exists (select 1 from user_role_assignments a join roles r on r.id = a.role_id
                                where a.user_id = u.id and a.revoked_at is null
                                  and (a.expires_at is null or a.expires_at > now()) and lower(r.name) <> 'student'))
             order by 2, u.id
             limit :limit
            """;

    private final EntityManager entityManager;
    private final UserRepository users;

    StaffDirectory(EntityManager entityManager, UserRepository users) {
        this.entityManager = entityManager;
        this.users = users;
    }

    /** Name and job title only: the list is open to everyone who can see assets. */
    @Transactional(readOnly = true)
    public List<StaffRef> search(Actor actor, String query) {
        String q = query == null || query.isBlank() ? null : query.trim().toLowerCase(Locale.ROOT);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(SEARCH).setParameter("tenantId", actor.tenantId())
                .setParameter("search", q).setParameter("limit", LIMIT).getResultList();
        return rows.stream().map(r -> new StaffRef((String) r[0], (String) r[1], (String) r[2])).toList();
    }

    /** The account behind an id sent by a client: of this tenant, or the request is refused. */
    StaffRef require(Actor actor, String userId) {
        return users.findByIdAndTenantId(userId, actor.tenantId()).map(StaffDirectory::ref)
                .orElseThrow(() -> AmsException.invalid("Không tìm thấy tài khoản nhân viên đã chọn"));
    }

    /** One place writes the holder, so id and name never drift apart. */
    static void hold(AmsAsset asset, String userId, String name) {
        asset.setOwnerUserId(name == null ? null : userId);
        asset.setOwnerUserName(name);
    }

    private static StaffRef ref(User u) {
        String name = u.getFullName() == null || u.getFullName().isBlank() ? u.getUsername() : u.getFullName();
        return new StaffRef(u.getId(), name, u.getJobTitle());
    }
}
