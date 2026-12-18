package com.error404.bondhunet.controller;

import com.error404.bondhunet.config.SessionKeys;
import com.error404.bondhunet.dto.PasswordForms;
import com.error404.bondhunet.dto.ProfileForm;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.User;
import com.error404.bondhunet.service.AuthFlowService;
import com.error404.bondhunet.service.Departments;
import com.error404.bondhunet.service.NotAllowedException;
import com.error404.bondhunet.service.Permissions;
import com.error404.bondhunet.service.PhoneNumbers;
import com.error404.bondhunet.service.ProfileService;
import com.error404.bondhunet.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;

/**
 * Profiles: everyone can open everyone's profile and the People list, and edit their own.
 * An Admin can edit anyone's name, department, batch and bio. Password and mobile number
 * can only be changed by the owner (the new number is checked with a 6-digit SMS code).
 */
@Controller
public class ProfileController {

    private final UserService userService;
    private final ProfileService profileService;
    private final AuthFlowService authFlow;
    private final com.error404.bondhunet.service.LoginCodeService loginCodes;

    public ProfileController(UserService userService, ProfileService profileService, AuthFlowService authFlow,
                             com.error404.bondhunet.service.LoginCodeService loginCodes) {
        this.loginCodes = loginCodes;
        this.userService = userService;
        this.profileService = profileService;
        this.authFlow = authFlow;
    }

    // ---------- People list ----------

    /**
     * Admin: everyone on BondhuNet. Teacher: only the people in channels they created.
     * Students and CRs don't have this page (they can still open a profile from a name in the chat).
     */
    @GetMapping("/people")
    public String people(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                         @RequestParam(required = false, defaultValue = "") String q,
                         @RequestParam(required = false) Role role,
                         @RequestParam(required = false) Long channel, Model model) {
        User viewer = viewer(userId);
        model.addAttribute("q", q);
        if (Permissions.canSeeAllPeople(viewer.getRole())) {
            model.addAttribute("people", profileService.people(q, role));
            model.addAttribute("role", role);
            model.addAttribute("allRoles", Role.values());
            return "people";
        }
        if (Permissions.canSeeChannelPeople(viewer.getRole())) {
            ProfileService.TeacherPeople view = profileService.channelPeople(viewer, q, channel);
            model.addAttribute("channels", view.channels());
            model.addAttribute("rows", view.people());
            model.addAttribute("channel", channel);
            return "people-teacher";
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The People list is for admins and teachers.");
    }

    // ---------- View ----------

    @GetMapping("/profile")
    public String myProfile(@SessionAttribute(SessionKeys.USER_ID) Long userId) {
        return "redirect:/users/" + userId;
    }

    @GetMapping("/users/{id}")
    public String profile(@SessionAttribute(SessionKeys.USER_ID) Long userId, @PathVariable Long id, Model model) {
        User viewer = viewer(userId);
        User profile = profileService.visibleProfile(viewer, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        boolean isMe = viewer.getId().equals(profile.getId());
        model.addAttribute("profile", profile);
        model.addAttribute("isMe", isMe);
        model.addAttribute("canEdit", Permissions.canEditProfile(viewer.getRole(), viewer.getId(), profile.getId()));
        model.addAttribute("showPhone", isMe || viewer.isAdmin());
        model.addAttribute("maskedPhone", PhoneNumbers.mask(profile.getPhone()));
        model.addAttribute("activity", profileService.activity(profile.getId()));
        return "profile";
    }

    // ---------- Edit ----------

    @GetMapping("/profile/edit")
    public String editMine(@SessionAttribute(SessionKeys.USER_ID) Long userId) {
        return "redirect:/users/" + userId + "/edit";
    }

    @GetMapping("/users/{id}/edit")
    public String editPage(@SessionAttribute(SessionKeys.USER_ID) Long userId, @PathVariable Long id, Model model) {
        User viewer = viewer(userId);
        User target = editable(viewer, id);
        return editView(viewer, target, model);
    }

    @PostMapping("/users/{id}/edit")
    public String save(@SessionAttribute(SessionKeys.USER_ID) Long userId, @PathVariable Long id,
                       @Valid @ModelAttribute("profileForm") ProfileForm form, BindingResult errors,
                       Model model, RedirectAttributes redirect) {
        User viewer = viewer(userId);
        User target = editable(viewer, id);
        if (!errors.hasFieldErrors("department") && !Departments.isAllowed(form.getDepartment(), target.getDepartment())) {
            errors.rejectValue("department", "invalid", "Please choose a department from the list.");
        }
        if (errors.hasErrors()) {
            return editView(viewer, target, model);
        }
        try {
            profileService.update(viewer, id, form);
        } catch (NotAllowedException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage());
        }
        redirect.addFlashAttribute("notice", "Profile saved.");
        return "redirect:/users/" + id;
    }

    @PostMapping("/profile/password")
    public String changePassword(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                                 @Valid @ModelAttribute("passwordForm") PasswordForms.Change form,
                                 BindingResult errors, Model model, RedirectAttributes redirect) {
        User me = viewer(userId);
        if (form.getPassword() != null && !form.getPassword().equals(form.getConfirmPassword())) {
            errors.rejectValue("confirmPassword", "mismatch", "The two passwords don't match.");
        }
        if (!errors.hasErrors()) {
            try {
                profileService.changePassword(me, form.getCurrentPassword(), form.getPassword());
                redirect.addFlashAttribute("notice", "Password changed.");
                return "redirect:/users/" + me.getId();
            } catch (NotAllowedException e) {
                errors.rejectValue("currentPassword", "wrong", e.getMessage());
            }
        }
        return editView(me, me, model);
    }

    /**
     * SMS mode: a new number is saved only after the 6-digit code sent TO that number is typed on /verify.
     * Campus-code mode: no SMS is sent, so the number is saved right away.
     */
    @PostMapping("/profile/phone")
    public String changePhone(@SessionAttribute(SessionKeys.USER_ID) Long userId,
                              @Valid @ModelAttribute("phoneForm") PasswordForms.Phone form, BindingResult errors,
                              Model model, HttpServletRequest request, RedirectAttributes redirect) {
        User me = viewer(userId);
        String phone = PhoneNumbers.normalize(form.getPhone());
        if (!errors.hasErrors()) {
            if (phone == null) {
                errors.rejectValue("phone", "invalid", "Enter a Bangladeshi mobile number, e.g. 01712345678.");
            } else if (phone.equals(me.getPhone())) {
                errors.rejectValue("phone", "same", "That's already your number.");
            } else if (userService.phoneTaken(phone)) {
                errors.rejectValue("phone", "taken", "Another account uses this number.");
            }
        }
        if (errors.hasErrors()) {
            return editView(me, me, model);
        }
        if (loginCodes.campusMode()) {
            userService.changePhone(me.getId(), phone);
            redirect.addFlashAttribute("notice", "Mobile number saved: " + PhoneNumbers.mask(phone) + ".");
            return "redirect:/users/" + me.getId();
        }
        authFlow.startPhoneChange(me, phone, request.getSession());
        return "redirect:/verify";
    }

    // ---------- Helpers ----------

    private String editView(User viewer, User target, Model model) {
        boolean isMe = viewer.getId().equals(target.getId());
        if (!model.containsAttribute("profileForm")) {
            model.addAttribute("profileForm", ProfileForm.of(target));
        }
        if (!model.containsAttribute("passwordForm")) {
            model.addAttribute("passwordForm", new PasswordForms.Change());
        }
        if (!model.containsAttribute("phoneForm")) {
            model.addAttribute("phoneForm", new PasswordForms.Phone());
        }
        List<String> departments = new ArrayList<>(Departments.ALL);
        if (target.getDepartment() != null && !departments.contains(target.getDepartment())) {
            departments.add(0, target.getDepartment());
        }
        model.addAttribute("target", target);
        model.addAttribute("isMe", isMe);
        model.addAttribute("departments", departments);
        model.addAttribute("maskedPhone", PhoneNumbers.mask(target.getPhone()));
        model.addAttribute("campusMode", loginCodes.campusMode());
        return "profile-edit";
    }

    private User viewer(Long userId) {
        return userService.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }

    private User editable(User viewer, Long id) {
        User target = userService.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!Permissions.canEditProfile(viewer.getRole(), viewer.getId(), target.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only edit your own profile.");
        }
        return target;
    }
}
