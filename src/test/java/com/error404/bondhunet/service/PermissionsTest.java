package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.service.Permissions.Task;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The fixed tasks of each role, as the faculty asked for. */
class PermissionsTest {

    private static final Long ME = 7L;
    private static final Long SOMEONE_ELSE = 9L;

    @Test
    void studentsChatJoinAndSeeProfiles() {
        assertEquals(java.util.Set.of(Task.CHAT, Task.PROFILES, Task.JOIN_PRIVATE), Permissions.tasksFor(Role.STUDENT));
        assertFalse(Permissions.canCreateChannel(Role.STUDENT));
        assertFalse(Permissions.canPostNotice(Role.STUDENT, ME, ME));
    }

    @Test
    void classRepsPostNoticesOnlyInTheirOwnChannels() {
        assertTrue(Permissions.canPostNotice(Role.CR, ME, ME));
        assertFalse(Permissions.canPostNotice(Role.CR, ME, SOMEONE_ELSE));
        assertFalse(Permissions.canPostNotice(Role.CR, ME, null));
        assertTrue(Permissions.canCreateChannel(Role.CR));
        assertFalse(Permissions.canCreatePublicChannel(Role.CR));
        assertTrue(Permissions.canSeeMembers(Role.CR, ME, ME));
        assertFalse(Permissions.canSeeMembers(Role.CR, ME, SOMEONE_ELSE));
    }

    @Test
    void teachersPostAnywhereAndModerateTheirChannels() {
        assertTrue(Permissions.canPostNotice(Role.TEACHER, ME, SOMEONE_ELSE));
        assertTrue(Permissions.canCreatePublicChannel(Role.TEACHER));
        assertTrue(Permissions.canDeleteMessage(Role.TEACHER, ME, SOMEONE_ELSE, Role.STUDENT, ME));
        assertFalse(Permissions.canDeleteMessage(Role.TEACHER, ME, SOMEONE_ELSE, Role.STUDENT, SOMEONE_ELSE));
        assertFalse(Permissions.can(Role.TEACHER, Task.MANAGE_USERS));
    }

    @Test
    void everyoneCanRemoveTheirOwnMessageOnly() {
        assertTrue(Permissions.canDeleteMessage(Role.STUDENT, ME, ME, Role.STUDENT, SOMEONE_ELSE));
        assertFalse(Permissions.canDeleteMessage(Role.STUDENT, ME, SOMEONE_ELSE, Role.STUDENT, ME));
        assertFalse(Permissions.canDeleteMessage(Role.STUDENT, null, null, null, null));
    }

    @Test
    void adminsCanDoEveryTask() {
        for (Task task : Task.values()) {
            assertTrue(Permissions.can(Role.ADMIN, task), task.name());
        }
        assertTrue(Permissions.canDeleteMessage(Role.ADMIN, ME, SOMEONE_ELSE, Role.ADMIN, SOMEONE_ELSE));
        assertTrue(Permissions.canSeeMembers(Role.ADMIN, ME, SOMEONE_ELSE));
    }

    @Test
    void everyoneEditsOnlyTheirOwnProfileExceptAdmins() {
        assertTrue(Permissions.canEditProfile(Role.STUDENT, ME, ME));
        assertFalse(Permissions.canEditProfile(Role.STUDENT, ME, SOMEONE_ELSE));
        assertFalse(Permissions.canEditProfile(Role.TEACHER, ME, SOMEONE_ELSE));
        assertTrue(Permissions.canEditProfile(Role.ADMIN, ME, SOMEONE_ELSE));
        assertFalse(Permissions.canEditProfile(Role.ADMIN, null, SOMEONE_ELSE));
        for (Role role : Role.values()) {
            assertTrue(Permissions.can(role, Task.PROFILES), role.name());
        }
    }

    @Test
    void nobodyButAnAdminCanRemoveAnAdminsMessage() {
        // the admin wrote in the teacher's own channel: the teacher still can't remove it
        assertFalse(Permissions.canDeleteMessage(Role.TEACHER, ME, SOMEONE_ELSE, Role.ADMIN, ME));
        assertFalse(Permissions.canDeleteMessage(Role.CR, ME, SOMEONE_ELSE, Role.ADMIN, ME));
        assertFalse(Permissions.canDeleteMessage(Role.STUDENT, ME, SOMEONE_ELSE, Role.ADMIN, ME));
        assertTrue(Permissions.canDeleteMessage(Role.ADMIN, ME, SOMEONE_ELSE, Role.ADMIN, ME));
    }

    @Test
    void peopleListIsForAdminsAndTeachersSeeTheirChannels() {
        assertTrue(Permissions.canSeeAllPeople(Role.ADMIN));
        assertFalse(Permissions.canSeeAllPeople(Role.TEACHER));
        assertFalse(Permissions.canSeeAllPeople(Role.STUDENT));
        assertTrue(Permissions.canSeeChannelPeople(Role.TEACHER));
        assertFalse(Permissions.canSeeChannelPeople(Role.CR));
        assertFalse(Permissions.canSeeChannelPeople(Role.STUDENT));
    }

    @Test
    void noRoleMeansNoTasks() {
        assertTrue(Permissions.tasksFor(null).isEmpty());
    }
}
