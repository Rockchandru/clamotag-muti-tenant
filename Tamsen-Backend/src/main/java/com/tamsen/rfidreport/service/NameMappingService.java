package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.model.NameMapping;
import com.tamsen.rfidreport.repository.NameMappingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NameMappingService {

    private final NameMappingRepository nameRepo;

    public NameMappingService(NameMappingRepository nameRepo) {
        this.nameRepo = nameRepo;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NameMapping saveNameMapping(NameMapping mapping) {
        return nameRepo.save(mapping);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deleteByEmployeeNumber(String employeeNumber) {
        nameRepo.deleteByEmployeeNumber(employeeNumber);
    }
}
