package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.PermissionType;
import com.tamsen.rfidreport.model.Permission;
import com.tamsen.rfidreport.model.RfidModule;
import com.tamsen.rfidreport.repository.ModuleRepository;
import com.tamsen.rfidreport.repository.PermissionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class PermissionSeeder implements CommandLineRunner {

    private final ModuleRepository moduleRepository;
    private final PermissionRepository permissionRepository;

    @Override
    public void run(String... args) {

        List<RfidModule> modules = moduleRepository.findAll();

        for (RfidModule module : modules) {

            createIfMissing(module, PermissionType.CREATE);
            createIfMissing(module, PermissionType.VIEW);
            createIfMissing(module, PermissionType.EDIT);
            createIfMissing(module, PermissionType.DELETE);
            createIfMissing(module, PermissionType.ALLOW_ALL);
        }
    }

    private void createIfMissing(RfidModule module, PermissionType type) {

        if (permissionRepository.existsByRfidModule_IdAndPermissionType(
                module.getId(), type)) {
            return;
        }

        Permission permission = new Permission();

        permission.setRfidModule(module);
        permission.setPermissionType(type);
        permission.setPermissionName(
                type.name().toLowerCase() + "_" + module.getModuleName()
        );
        permission.setDescription(
                type.name() + " " + module.getDescription()
        );

        permissionRepository.save(permission);
    }
}