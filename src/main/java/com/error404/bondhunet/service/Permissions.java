package com.error404.bondhunet.service;

import com.error404.bondhunet.entity.Role;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The fixed tasks of each role: the one place that decides who may do what.
 * Controllers call these checks on the server before every action, so hiding a
 * button is never the only protection. Pure Java (no database), so it is easy to unit-test.
 *
 *                              Student  CR    Teacher  Admin
 *   Read and chat                 x      x       x       x
 *   Open profiles, edit own       x      x       x       x
 *   People in own channels                       x
 *   People list (everyone)                               x
 *   Join private with a code      x      x       x       x
 *   Post official notices                own     x       x
 *   Create private channels              x       x       x
 *   Create public channels                       x       x
 *   See members of own channels          x       x       x (all)
 *   Remove messages in own channels              x       x (all)
 *   Manage users, roles, profiles                        x
 *   See, change or delete any channel                    x   (public and private)
 */
public final class Permissions {

    public enum Task {
        CHAT("Read and chat in channels"),
        PROFILES("Open a profile from a name and edit their own"),
        JOIN_PRIVATE("Join private channels with a code"),
        POST_NOTICE("Post official notices"),
        CREATE_PRIVATE_CHANNEL("Create private channels"),
        CREATE_PUBLIC_CHANNEL("Create public channels"),
        SEE_MEMBERS("See who is in their channels"),
        SEARCH_CHANNEL_PEOPLE("Search the people in all channels they created"),
        REMOVE_MESSAGES("Remove messages in their channels"),
        MANAGE_USERS("See the People list; approve, block, change roles and edit profiles"),
        MANAGE_ALL_CHANNELS("See every channel (public and private), change or delete it");

        private final String label;

        Task(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private Permissions() {
    }

    public static Set<Task> tasksFor(Role role) {
        if (role == null) {
            return EnumSet.noneOf(Task.class);
        }
        return switch (role) {
            case STUDENT -> EnumSet.of(Task.CHAT, Task.PROFILES, Task.JOIN_PRIVATE);
            case CR -> EnumSet.of(Task.CHAT, Task.PROFILES, Task.JOIN_PRIVATE, Task.POST_NOTICE,
                    Task.CREATE_PRIVATE_CHANNEL, Task.SEE_MEMBERS);
            case TEACHER -> EnumSet.of(Task.CHAT, Task.PROFILES, Task.JOIN_PRIVATE, Task.POST_NOTICE,
                    Task.CREATE_PRIVATE_CHANNEL, Task.CREATE_PUBLIC_CHANNEL, Task.SEE_MEMBERS,
                    Task.SEARCH_CHANNEL_PEOPLE, Task.REMOVE_MESSAGES);
            case ADMIN -> EnumSet.allOf(Task.class);
        };
    }

    public static boolean can(Role role, Task task) {
        return tasksFor(role).contains(task);
    }

    /** Roles in the order the matrix shows them. */
    public static List<Role> matrixRoles() {
        return List.of(Role.STUDENT, Role.CR, Role.TEACHER, Role.ADMIN);
    }

    public static List<Task> allTasks() {
        return List.of(Task.values());
    }

    // ---------- Checks that depend on the channel or message ----------

    public static boolean canCreateChannel(Role role) {
        return can(role, Task.CREATE_PRIVATE_CHANNEL);
    }

    public static boolean canCreatePublicChannel(Role role) {
        return can(role, Task.CREATE_PUBLIC_CHANNEL);
    }

    /** Admin and Teacher: any channel they can open. CR: only channels the CR created. */
    public static boolean canPostNotice(Role role, Long userId, Long channelCreatorId) {
        if (role == Role.ADMIN || role == Role.TEACHER) {
            return true;
        }
        return role == Role.CR && isOwner(userId, channelCreatorId);
    }

    /**
     * Who may remove a message:
     * - an Admin: any message;
     * - an Admin's message: only an Admin, even in a Teacher's own channel;
     * - everyone else: their own messages, and a Teacher also others' messages in channels they created.
     * (Messages can't be edited at all, so this is the only change anyone can make to a message.)
     */
    public static boolean canDeleteMessage(Role role, Long userId, Long authorId, Role authorRole, Long channelCreatorId) {
        if (role == Role.ADMIN) {
            return true;
        }
        if (authorRole == Role.ADMIN) {
            return false;
        }
        if (userId != null && userId.equals(authorId)) {
            return true;
        }
        return can(role, Task.REMOVE_MESSAGES) && isOwner(userId, channelCreatorId);
    }

    /** The full People list (everyone on BondhuNet) is for admins only. */
    public static boolean canSeeAllPeople(Role role) {
        return role == Role.ADMIN;
    }

    /** A Teacher sees, and can search, the people in the channels they created. */
    public static boolean canSeeChannelPeople(Role role) {
        return role == Role.TEACHER;
    }

    /** Admin: every channel. Teacher and CR: channels they created. */
    public static boolean canSeeMembers(Role role, Long userId, Long channelCreatorId) {
        if (role == Role.ADMIN) {
            return true;
        }
        return can(role, Task.SEE_MEMBERS) && isOwner(userId, channelCreatorId);
    }

    /** Your own profile, or anyone's if you are an Admin. Password and phone stay with the owner. */
    public static boolean canEditProfile(Role role, Long userId, Long profileId) {
        if (userId == null || profileId == null) {
            return false;
        }
        return userId.equals(profileId) || role == Role.ADMIN;
    }

    private static boolean isOwner(Long userId, Long channelCreatorId) {
        return userId != null && userId.equals(channelCreatorId);
    }
}
