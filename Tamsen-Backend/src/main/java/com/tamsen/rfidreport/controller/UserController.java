package com.tamsen.rfidreport.controller;
import com.tamsen.rfidreport.config.TenantContext;
import com.tamsen.rfidreport.model.*;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tamsen.rfidreport.dto.UserDTO;
import com.tamsen.rfidreport.repository.ModuleRepository;
import com.tamsen.rfidreport.repository.UserRepository;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
public class UserController {

    private final UserRepository userRepository;
    private final ModuleRepository moduleRepository;
    public UserController(UserRepository userRepository, ModuleRepository moduleRepository) {
        this.userRepository = userRepository;
        this.moduleRepository = moduleRepository;
    }

    @GetMapping("/test")
    public String test()
    {
        return "Testing..";
    }

    @GetMapping("/modules")
    public List<RfidModule> getAllModules() {
        return moduleRepository.findAll();

    }

    @GetMapping("/allusers")
    public List<UserDTO> getAllUsers() {

        List<User> users = userRepository.findAllUsersInClientScope(TenantContext.getClientCode());

        return users.stream().map(user -> {
            UserDTO dto = new UserDTO();
            dto.setUsername(user.getUsername());
            dto.setFullName(user.getFullName());
            dto.setEmail(user.getEmail());

            // Roles: collect role names from userRoles (handles multiple roles)
            List<String> roleNames = Optional.ofNullable(user.getUserRoles())
                    .orElse(Collections.emptySet())
                    .stream()
                    .map(UserRole::getRole)
                    .filter(Objects::nonNull)
                    .map(Role::getRoleName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            dto.setRoles(roleNames);

            // Permissions: explicit user permissions (UserPermission entries)
            List<String> perms = Optional.ofNullable(user.getPermissions())
                    .orElse(Collections.emptySet())
                    .stream()
                    .map(up -> up.getPermission())
                    .filter(Objects::nonNull)
                    .map(Permission::getPermissionName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            dto.setPermissions(perms);

            // selectedRoleId and hideScreen
            dto.setSelectedRoleId(user.getSelectedRoleId());
            Map<String, Object> prefs = user.getPreferences();
            dto.setHideScreen(prefs != null && Boolean.TRUE.equals(prefs.get("hideScreen")));

            return dto;
        }).collect(Collectors.toList());
    }





















//  below here  rolebased implementation before the code

    /*@GetMapping("/allusers")
    public List<UserDTO> getAllUsers() {

        List<User> users = userRepository.findAll();
        return users.stream().map(user -> {
            UserDTO dto = new UserDTO();
            dto.setUsername(user.getUsername());
            dto.setFullName(user.getFullName());
            dto.setEmail(user.getEmail());

            // roles
//            List<String> roleNames = user.getRoles().stream()
//                    .map(ur -> ur.getRole().getRoleName())
//                    .collect(Collectors.toList());
            List<String> roleNames = user.getUserRoles().stream()
                    .map(UserRole::getRole)
                    .filter(Objects::nonNull)
                    .map(Role::getRoleName)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            dto.setRoles(roleNames);

            // permissions
            List<String> perms = user.getPermissions().stream()
                    .map(up -> up.getPermission().getPermissionName())
                    .collect(Collectors.toList());
            dto.setPermissions(perms);

            return dto;
        }).collect(Collectors.toList());

    }*/
}
