package com.erg.ergspringboot.platform.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WorkspaceCapabilityMapperTest {
    @Test
    void mapsLegacyPortalAtTheCompatibilityBoundary() {
        assertEquals(WorkspaceCapability.ADMIN, WorkspaceCapabilityMapper.fromLegacyPortal("lcms").orElseThrow());
        assertEquals(WorkspaceCapability.TEACHER, WorkspaceCapabilityMapper.fromLegacyPortal("lms").orElseThrow());
        assertEquals(WorkspaceCapability.STUDENT, WorkspaceCapabilityMapper.fromLegacyPortal("ELEARNING").orElseThrow());
        assertEquals(WorkspaceCapability.CRM, WorkspaceCapabilityMapper.fromLegacyPortal("crm").orElseThrow());
    }

    @Test
    void rejectsUnknownOrBlankPortalNames() {
        assertTrue(WorkspaceCapabilityMapper.fromLegacyPortal("author").isEmpty());
        assertTrue(WorkspaceCapabilityMapper.fromLegacyPortal(" ").isEmpty());
        assertTrue(WorkspaceCapabilityMapper.fromLegacyPortal(null).isEmpty());
    }

    @Test
    void projectsCanonicalWorkspaceCapabilitiesWithoutChangingLegacyPortals() {
        assertEquals(java.util.List.of("ADMIN", "TEACHER"), WorkspaceCapabilityMapper.canonicalWorkspaces(java.util.List.of("lms", "lcms", "lms")));
    }

    @Test
    void workspacesComeFromWorkspacePermissionsOnly() {
        // roles and ordinary permission prefixes no longer open a workspace
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.canonicalWorkspaces(
                java.util.List.of(), java.util.List.of("teacher", "admin", "student", "lms.instructor"),
                java.util.List.of("crm.lead.read", "admin.content.read", "elearning.dashboard.read", "lms.class.read")));
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                java.util.List.of("system.admin", "lms.learner"),
                java.util.List.of("lms.quiz.play", "elearning.student.preview"), java.util.List.of()));
        // each *.workspace.access opens exactly its own workspace
        assertEquals(java.util.List.of("ADMIN", "CRM", "STUDENT", "TEACHER"),
                WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                        java.util.List.of(), java.util.List.of("admin.workspace.access", "teacher.workspace.access",
                                "student.workspace.access", "CRM.workspace.access"), java.util.List.of()));
        assertEquals(java.util.List.of("TEACHER"), WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                java.util.List.of(), java.util.List.of("teacher.workspace.access", "admin.workspace.access"),
                java.util.List.of("admin.workspace.access")));
        assertEquals(java.util.List.of("lcms", "lms"), WorkspaceCapabilityMapper.legacyPortalsFor(
                java.util.List.of(), java.util.List.of(), java.util.List.of("admin.workspace.access", "teacher.workspace.access")));
    }

    @Test
    void amsWorkspaceOpensOnlyWithItsOwnAccessPermission() {
        assertEquals(java.util.List.of("AMS"), WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                java.util.List.of(), java.util.List.of("ams.workspace.access", "ams.read"), java.util.List.of()));
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.canonicalWorkspacesFromVerifiedGrants(
                java.util.List.of(), java.util.List.of("ams.read", "ams.manage"), java.util.List.of()));
        assertEquals(java.util.List.of("ams"), WorkspaceCapabilityMapper.legacyPortalsFor(
                java.util.List.of(), java.util.List.of(), java.util.List.of("ams.workspace.access")));
    }

    @Test
    void wildcardProjectsEveryWorkspaceOnlyForAPlatformWidePrincipal() {
        assertEquals(
                java.util.List.of("ADMIN", "AMS", "CRM", "STUDENT", "TEACHER"),
                WorkspaceCapabilityMapper.canonicalWorkspaces(
                        java.util.List.of(), java.util.List.of("system.super_admin"), java.util.List.of("*")));
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.canonicalWorkspaces(
                java.util.List.of(), java.util.List.of("global_admin", "erg_super_admin"), java.util.List.of("*")));
        assertEquals(java.util.List.of("*"), WorkspaceCapabilityMapper.legacyPortalsFor(
                java.util.List.of(), java.util.List.of("system.super_admin"), java.util.List.of("*")));
    }

    @Test
    void bareWildcardWithoutTheSystemRoleGrantsNoWorkspace() {
        // P3-1: a client-sent "*" portal or a tenant-level "*" grant is not platform-wide.
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.canonicalWorkspaces(
                java.util.List.of("*"), java.util.List.of(), java.util.List.of("*")));
        assertEquals(java.util.List.of(), WorkspaceCapabilityMapper.legacyPortalsFor(
                java.util.List.of("*"), java.util.List.of("tenant_admin"), java.util.List.of("*")));
    }

    @Test
    void unknownRoleOrPermissionCannotGrantAWorkspace() {
        assertEquals(
                java.util.List.of(),
                WorkspaceCapabilityMapper.canonicalWorkspaces(
                        java.util.List.of(),
                        java.util.List.of("auditor"),
                        java.util.List.of("reports.read")));
    }
}
