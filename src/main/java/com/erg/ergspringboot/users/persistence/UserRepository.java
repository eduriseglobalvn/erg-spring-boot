package com.erg.ergspringboot.users.persistence;

import com.erg.ergspringboot.users.persistence.User;
import com.erg.ergspringboot.users.persistence.UserAccessRowProjection;
import com.erg.ergspringboot.users.persistence.UserEffectivePermissionProjection;
import com.erg.ergspringboot.users.persistence.UserListItemProjection;
import com.erg.ergspringboot.users.persistence.UserRoleNameProjection;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface UserRepository extends JpaRepository<User, String> {

    Optional<User> findByEmailIgnoreCase(String email);

    Optional<User> findByUsernameIgnoreCaseOrEmailIgnoreCase(String username, String email);

    @EntityGraph(attributePaths = {"roles", "roles.permissions", "permissionOverrides", "accessScopes"})
    @Query("""
            select u from User u
            where u.tenantId = :tenantId
            and (lower(u.username) = lower(:username) or lower(u.email) = lower(:email))
            """)
    Optional<User> findWithDetailsByTenantAndIdentifier(
            @Param("tenantId") String tenantId,
            @Param("username") String username,
            @Param("email") String email
    );

    @Query(value = "select id from users where lower(username) = lower(:identifier) or lower(email) = lower(:identifier)", nativeQuery = true)
    Optional<String> findIdForLogin(@Param("identifier") String identifier);

    @Query(value = "select id from users where id = :userId for update", nativeQuery = true)
    Optional<String> lockIdForSessionMutation(@Param("userId") String userId);

    @EntityGraph(attributePaths = {"roles", "roles.permissions", "permissionOverrides"})
    @Query("select u from User u where u.id = :id")
    Optional<User> findForLoginById(@Param("id") String id);

    default Optional<User> findForLogin(String identifier) {
        return findIdForLogin(identifier).flatMap(this::findForLoginById);
    }

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByRecoveryEmailIgnoreCaseAndIdNot(String recoveryEmail, String id);

    Optional<User> findByIdAndTenantId(String id, String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id and u.tenantId = :tenantId")
    Optional<User> lockForAuthzVersion(@Param("id") String id, @Param("tenantId") String tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.tenantId = :tenantId and u.id in :ids order by u.id")
    List<User> lockAuthzVersions(
            @Param("tenantId") String tenantId,
            @Param("ids") Collection<String> ids);

    @Query("select u from User u where u.tenantId = :tenantId and u.id in :ids and upper(u.status) = 'ACTIVE'")
    List<User> findByTenantIdAndIdIn(
            @Param("tenantId") String tenantId,
            @Param("ids") Collection<String> ids);

    @Query("""
            select u.id from User u
            where u.tenantId = :tenantId
              and (u.status is null or lower(u.status) = 'active')
              and exists (
                  select 1 from EmployeeProfile e
                  where e.tenantId = :tenantId and e.userId = u.id and e.terminatedAt is null)
            order by u.fullName asc, u.id asc
            """)
    List<String> findActiveStaffUserIds(@Param("tenantId") String tenantId, Pageable pageable);

    @Query("select u from User u where u.tenantId = :tenantId and u.id in :ids")
    List<User> findByTenantIdAndIdInAnyStatus(
            @Param("tenantId") String tenantId,
            @Param("ids") Collection<String> ids);

    /** Any status, with the roles and permissions an authority check reads, so a batch loads them in one go. */
    @EntityGraph(attributePaths = {"roles", "roles.permissions"})
    @Query("select u from User u where u.tenantId = :tenantId and u.id in :ids")
    List<User> findWithAuthorityByTenantIdAndIdIn(
            @Param("tenantId") String tenantId,
            @Param("ids") Collection<String> ids);

    Optional<User> findFirstByTenantIdOrderByCreatedAtAsc(String tenantId);

    @EntityGraph(attributePaths = {"roles", "roles.permissions", "permissionOverrides", "accessScopes"})
    Optional<User> findWithDetailsByIdAndTenantId(String id, String tenantId);

    @Query(
            value = """
                    select new com.erg.ergspringboot.users.persistence.UserListItemProjection(
                        u.id,
                        u.email,
                        u.fullName,
                        u.avatarUrl,
                        u.phone,
                        u.status,
                        u.provider,
                        u.accountType,
                        u.lastLoginProvider,
                        u.isProfileCompleted,
                        u.lastLoginAt,
                        u.createdAt
                    )
                    from User u
                    where u.tenantId = :tenantId
                    and (cast(:search as string) is null
                        or lower(u.email) like concat('%', cast(:search as string), '%')
                        or lower(coalesce(u.fullName, '')) like concat('%', cast(:search as string), '%')
                        or lower(coalesce(u.phone, '')) like concat('%', cast(:search as string), '%'))
                    and ((cast(:status as string) is null and lower(coalesce(u.status, '')) <> 'deleted')
                        or lower(u.status) = cast(:status as string))
                    and (cast(:role as string) is null or exists (
                        select 1 from u.roles r
                        where lower(r.name) = cast(:role as string)
                    ))
                    and (not (exists (select 1 from u.roles r where r.id in :studentRoleIds)
                              or exists (select 1 from UserRoleAssignment a where a.userId = u.id and a.roleId in :studentRoleIds
                                         and a.revokedAt is null and (a.expiresAt is null or a.expiresAt > current_timestamp)))
                         or exists (select 1 from u.roles r where r.id in :staffRoleIds)
                         or exists (select 1 from UserRoleAssignment a where a.userId = u.id and a.roleId in :staffRoleIds
                                    and a.revokedAt is null and (a.expiresAt is null or a.expiresAt > current_timestamp)))
                    order by u.createdAt desc
                    """,
            countQuery = """
                    select count(u.id)
                    from User u
                    where u.tenantId = :tenantId
                    and (cast(:search as string) is null
                        or lower(u.email) like concat('%', cast(:search as string), '%')
                        or lower(coalesce(u.fullName, '')) like concat('%', cast(:search as string), '%')
                        or lower(coalesce(u.phone, '')) like concat('%', cast(:search as string), '%'))
                    and ((cast(:status as string) is null and lower(coalesce(u.status, '')) <> 'deleted')
                        or lower(u.status) = cast(:status as string))
                    and (cast(:role as string) is null or exists (
                        select 1 from u.roles r
                        where lower(r.name) = cast(:role as string)
                    ))
                    and (not (exists (select 1 from u.roles r where r.id in :studentRoleIds)
                              or exists (select 1 from UserRoleAssignment a where a.userId = u.id and a.roleId in :studentRoleIds
                                         and a.revokedAt is null and (a.expiresAt is null or a.expiresAt > current_timestamp)))
                         or exists (select 1 from u.roles r where r.id in :staffRoleIds)
                         or exists (select 1 from UserRoleAssignment a where a.userId = u.id and a.roleId in :staffRoleIds
                                    and a.revokedAt is null and (a.expiresAt is null or a.expiresAt > current_timestamp)))
                    """
    )
    Page<UserListItemProjection> findAdminListItems(
            @Param("tenantId") String tenantId,
            @Param("search") String search,
            @Param("status") String status,
            @Param("role") String role,
            @Param("studentRoleIds") Collection<String> studentRoleIds,
            @Param("staffRoleIds") Collection<String> staffRoleIds,
            Pageable pageable
    );

    @Query("""
            select new com.erg.ergspringboot.users.persistence.UserRoleNameProjection(u.id, r.name)
            from User u
            join u.roles r
            where u.id in :userIds
            order by u.id asc, lower(r.name) asc
            """)
    List<UserRoleNameProjection> findRoleNamesByUserIds(@Param("userIds") Collection<String> userIds);

    @Query("""
            select distinct u
            from User u
            left join u.roles r
            where u.tenantId = :tenantId
            and (u.status is null or lower(u.status) = 'active')
            and (r.id in ('role_lms_teacher', 'role_lms_subject_teacher')
                   or exists (select 1 from UserRoleAssignment a
                              where a.userId = u.id and a.tenantId = :tenantId
                                and a.roleId in ('role_lms_teacher', 'role_lms_subject_teacher')
                                and a.revokedAt is null
                                and (a.expiresAt is null or a.expiresAt > current_timestamp)))
            """)
    List<User> findCalendarTeachersByTenant(@Param("tenantId") String tenantId);

    @Query("""
            select distinct u from User u
            left join u.roles r
            where u.tenantId = :tenantId
              and (u.status is null or lower(u.status) = 'active')
              and (r.id in ('role_lms_teacher', 'role_lms_subject_teacher')
                   or exists (select 1 from UserRoleAssignment a
                              where a.userId = u.id and a.tenantId = :tenantId
                                and a.roleId in ('role_lms_teacher', 'role_lms_subject_teacher')
                                and a.revokedAt is null
                                and (a.expiresAt is null or a.expiresAt > current_timestamp)))
            """)
    List<User> findCalendarTeachersByTenant(@Param("tenantId") String tenantId, Pageable pageable);

    @Query("""
            select distinct u
            from User u
            left join u.roles r
            left join u.accessScopes scope
            where u.tenantId = :tenantId
            and (u.status is null or lower(u.status) = 'active')
            and (r.id in ('role_lms_teacher', 'role_lms_subject_teacher')
                   or exists (select 1 from UserRoleAssignment a
                              where a.userId = u.id and a.tenantId = :tenantId
                                and a.roleId in ('role_lms_teacher', 'role_lms_subject_teacher')
                                and a.revokedAt is null
                                and (a.expiresAt is null or a.expiresAt > current_timestamp)))
            and (
                scope.educationUnitId in :schoolIds
                or scope.educationUnitId is null
            )
            """)
    List<User> findCalendarTeachersByTenantAndSchoolIds(
            @Param("tenantId") String tenantId,
            @Param("schoolIds") Collection<String> schoolIds
    );

    @Query("""
            select distinct u from User u
            left join u.roles r
            left join u.accessScopes scope
            where u.tenantId = :tenantId
              and (u.status is null or lower(u.status) = 'active')
              and (r.id in ('role_lms_teacher', 'role_lms_subject_teacher')
                   or exists (select 1 from UserRoleAssignment a
                              where a.userId = u.id and a.tenantId = :tenantId
                                and a.roleId in ('role_lms_teacher', 'role_lms_subject_teacher')
                                and a.revokedAt is null
                                and (a.expiresAt is null or a.expiresAt > current_timestamp)))
              and (scope.educationUnitId in :schoolIds or scope.educationUnitId is null)
            """)
    List<User> findCalendarTeachersByTenantAndSchoolIds(
            @Param("tenantId") String tenantId,
            @Param("schoolIds") Collection<String> schoolIds,
            Pageable pageable
    );

    @Query(
            value = """
                    select new com.erg.ergspringboot.users.persistence.UserAccessRowProjection(
                        u.id,
                        u.fullName,
                        u.email,
                        u.status,
                        count(distinct r.id),
                        count(distinct s.id),
                        u.createdAt
                    )
                    from User u
                    left join u.roles r
                    left join u.accessScopes s
                    where u.tenantId = :tenantId
                    and (:search is null
                        or lower(u.email) like lower(concat('%', :search, '%'))
                        or lower(coalesce(u.fullName, '')) like lower(concat('%', :search, '%'))
                        or lower(coalesce(u.phone, '')) like lower(concat('%', :search, '%')))
                    and ((:status is null and lower(coalesce(u.status, '')) <> 'deleted')
                        or lower(u.status) = lower(:status))
                    and (:roleId is null or exists (
                        select 1 from u.roles roleFilter
                        where roleFilter.id = :roleId
                    ))
                    group by u.id, u.fullName, u.email, u.status, u.createdAt
                    order by u.createdAt desc, u.id asc
                    """,
            countQuery = """
                    select count(u.id)
                    from User u
                    where u.tenantId = :tenantId
                    and (:search is null
                        or lower(u.email) like lower(concat('%', :search, '%'))
                        or lower(coalesce(u.fullName, '')) like lower(concat('%', :search, '%'))
                        or lower(coalesce(u.phone, '')) like lower(concat('%', :search, '%')))
                    and ((:status is null and lower(coalesce(u.status, '')) <> 'deleted')
                        or lower(u.status) = lower(:status))
                    and (:roleId is null or exists (
                        select 1 from u.roles roleFilter
                        where roleFilter.id = :roleId
                    ))
                    """
    )
    Page<UserAccessRowProjection> findAccessManagementRows(
            @Param("tenantId") String tenantId,
            @Param("search") String search,
            @Param("roleId") String roleId,
            @Param("status") String status,
            Pageable pageable
    );

    @Query("""
            select distinct new com.erg.ergspringboot.users.persistence.UserEffectivePermissionProjection(
                u.id,
                p.name,
                concat('role:', r.name)
            )
            from User u
            join u.roles r
            join r.permissions p
            where u.id in :userIds
            order by u.id asc, p.name asc
            """)
    List<UserEffectivePermissionProjection> findRoleEffectivePermissionsByUserIds(
            @Param("userIds") Collection<String> userIds
    );

    @Query("""
            select new com.erg.ergspringboot.users.persistence.UserEffectivePermissionProjection(
                u.id,
                override.permission,
                concat('override:', override.grantType)
            )
            from User u
            join u.permissionOverrides override
            where u.id in :userIds
            order by u.id asc, override.permission asc
            """)
    List<UserEffectivePermissionProjection> findOverrideEffectivePermissionsByUserIds(
            @Param("userIds") Collection<String> userIds
    );

    /**
     * Ids of ACTIVE users of the tenant who hold {@code permission} through a direct role, an active scoped role
     * assignment or an unexpired grant override, and have no unexpired deny/revoke override for it. Mirrors
     * EffectivePermissionResolver for one permission (a deny wins); the {@code *} wildcard is not expanded.
     * Users whose employee profile says they had left before {@code date} or join after it are excluded; users
     * without a profile are kept. The holders are collected first (IN ... UNION): a per-user EXISTS scanned user_roles once for
     * every user of the tenant.
     */
    @Query(value = """
            select u.id from users u
            where u.tenant_id = :tenantId and upper(u.status) = 'ACTIVE'
              and u.id in (select ur.user_id from user_roles ur
                           join role_permissions rp on rp.role_id = ur.role_id
                           join permissions p on p.id = rp.permission_id
                           where lower(p.name) = lower(:permission)
                           union
                           select a.user_id from user_role_assignments a
                           join role_permissions rp on rp.role_id = a.role_id
                           join permissions p on p.id = rp.permission_id
                           where a.tenant_id = :tenantId and a.revoked_at is null
                             and (a.expires_at is null or a.expires_at > now())
                             and lower(p.name) = lower(:permission)
                           union
                           select o.user_id from user_permissions o
                           where lower(trim(o.permission)) = lower(:permission)
                             and (o.expires_at is null or o.expires_at > now())
                             and lower(trim(coalesce(o.grant_type, ''))) in ('', 'grant', 'allow'))
              and not exists (select 1 from user_permissions o
                              where o.user_id = u.id and lower(trim(o.permission)) = lower(:permission)
                                and (o.expires_at is null or o.expires_at > now())
                                and lower(trim(coalesce(o.grant_type, ''))) not in ('', 'grant', 'allow'))
              and not exists (select 1 from employee_profiles ep
                              where ep.user_id = u.id and ep.tenant_id = u.tenant_id
                                and (ep.terminated_at < :date or ep.joined_at > :date))
            order by u.id
            """, nativeQuery = true)
    List<String> findActiveUserIdsHoldingPermission(@Param("tenantId") String tenantId,
            @Param("permission") String permission, @Param("date") java.time.LocalDate date);

    /**
     * Ids of ACTIVE users of the tenant whose {@code *} counts: they hold the {@code system.super_admin} role and the
     * {@code *} permission, each directly or through an active scoped assignment, as
     * {@code AuthorizationCapabilityPolicy.isPlatformWide} requires. A deny of {@code *} or of {@code permission}
     * wins; employment dates as in {@link #findActiveUserIdsHoldingPermission}.
     */
    @Query(value = """
            select u.id from users u
            where u.tenant_id = :tenantId and upper(u.status) = 'ACTIVE'
              and u.id in (select ur.user_id from user_roles ur
                           join roles r on r.id = ur.role_id
                           where lower(r.name) = 'system.super_admin'
                           union
                           select a.user_id from user_role_assignments a
                           join roles r on r.id = a.role_id
                           where a.tenant_id = :tenantId and a.revoked_at is null
                             and (a.expires_at is null or a.expires_at > now())
                             and lower(r.name) = 'system.super_admin')
              and u.id in (select ur.user_id from user_roles ur
                           join role_permissions rp on rp.role_id = ur.role_id
                           join permissions p on p.id = rp.permission_id
                           where p.name = '*'
                           union
                           select a.user_id from user_role_assignments a
                           join role_permissions rp on rp.role_id = a.role_id
                           join permissions p on p.id = rp.permission_id
                           where a.tenant_id = :tenantId and a.revoked_at is null
                             and (a.expires_at is null or a.expires_at > now())
                             and p.name = '*')
              and not exists (select 1 from user_permissions o
                              where o.user_id = u.id and lower(trim(o.permission)) in ('*', lower(:permission))
                                and (o.expires_at is null or o.expires_at > now())
                                and lower(trim(coalesce(o.grant_type, ''))) not in ('', 'grant', 'allow'))
              and not exists (select 1 from employee_profiles ep
                              where ep.user_id = u.id and ep.tenant_id = u.tenant_id
                                and (ep.terminated_at < :date or ep.joined_at > :date))
            order by u.id
            """, nativeQuery = true)
    List<String> findActiveWildcardUserIds(@Param("tenantId") String tenantId,
            @Param("permission") String permission, @Param("date") LocalDate date);

    /**
     * Ids of ACTIVE users of the tenant holding the role named {@code roleName} directly or by an active assignment. The holders are
     * collected first (IN ... UNION): the per-user EXISTS form scanned user_roles and roles once for every user of the tenant
     * (production, 30/12/2026: 10,906 blocks and 30 ms a call).
     */
    @Query(value = """
            select u.id from users u
            where u.tenant_id = :tenantId and upper(u.status) = 'ACTIVE'
              and u.id in (select ur.user_id from user_roles ur join roles r on r.id = ur.role_id
                           where lower(r.name) = lower(:roleName)
                           union
                           select a.user_id from user_role_assignments a join roles r on r.id = a.role_id
                           where a.tenant_id = :tenantId and a.revoked_at is null
                             and (a.expires_at is null or a.expires_at > now())
                             and lower(r.name) = lower(:roleName))
            order by u.id
            """, nativeQuery = true)
    List<String> findActiveUserIdsHoldingRole(@Param("tenantId") String tenantId, @Param("roleName") String roleName);
}
