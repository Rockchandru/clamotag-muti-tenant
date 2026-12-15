package com.tamsen.rfidreport.service;

import com.tamsen.rfidreport.dto.MainResponseDTO;
import com.tamsen.rfidreport.exception.CustomMessageException;
import com.tamsen.rfidreport.repository.EmployeeSwipeRepository;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
@Slf4j
public class MainService {

    @Autowired
    private EmployeeSwipeRepository repository;

    public Page<MainResponseDTO> getByDate(LocalDate fromDate,LocalDate toDate, int pageNo,Authentication authentication) {

        //Authentication authentication;

        Pageable pageable = PageRequest.of(pageNo, 100, Sort.by(Sort.Direction.DESC, "sno"));

        Page<Object[]> page = repository.findByDateRange(fromDate, toDate, pageable);
        return page.map(this::mapToDTO);
    }

    private MainResponseDTO mapToDTO(Object[] obj) {

        LocalDate date = obj[0] != null ? ((java.sql.Date) obj[0]).toLocalDate() : null;
        LocalTime time = obj[1] != null ? ((java.sql.Time) obj[1]).toLocalTime() : null;
        return new MainResponseDTO(
                date, time, (String) obj[2], (String) obj[3],  (String) obj[4],  (String) obj[5],
                (String) obj[6], (String) obj[7],  (String) obj[8], (String) obj[9], (String) obj[10], (String) obj[11]
        );
    }




    // dp to remove the record below the service method only remove older data , not remove the records last 3 month
    @Transactional
    public int deleteRecords(LocalDate fromDate,
                             LocalDate toDate,
                             LocalDate singleDate,
                             Authentication authentication) {

        // Convert single date to range
        if (singleDate != null) {
            fromDate = singleDate;
            toDate = singleDate;
        }

        // Validation
        if (fromDate == null || toDate == null) {
            throw new CustomMessageException(
                    HttpStatus.BAD_REQUEST,
                    "DATE-400",
                    "Date is required"
            );
        }

        if (fromDate.isAfter(toDate)) {
            throw new CustomMessageException(
                    HttpStatus.BAD_REQUEST,
                    "DATE-403",
                    "fromDate must be before toDate"
            );
        }

        //  LAST 3 MONTHS PROTECTION (CURRENT + PREVIOUS 2 MONTHS)
        LocalDate protectedLimit = LocalDate.now().minusMonths(3);

        /*
         *  BLOCK IF ANY PART OF RANGE TOUCHES LAST 3 MONTHS
         * Example:
         * Today = April 2026 , protectedLimit = January 2026
         * So Jan 2026 onwards = NOT allowed
         *
         *
         */
        if (!toDate.isBefore(protectedLimit)) {
            throw new CustomMessageException(
                    HttpStatus.BAD_REQUEST,
                    "DATE-402",
                    "Last 3 months data cannot be deleted"
            );
        }

        //  SAFE DELETE
        return repository.deleteByDateRange(fromDate, toDate);
    }



    // find full month

    public List<String> getAvailableMonths() {
        return repository.findAvailableMonths();
    }
}
