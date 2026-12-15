
package com.tamsen.rfidreport.repository;

import com.tamsen.rfidreport.model.BulkJobStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BulkJobRepo extends JpaRepository<BulkJobStatus, Long> {}