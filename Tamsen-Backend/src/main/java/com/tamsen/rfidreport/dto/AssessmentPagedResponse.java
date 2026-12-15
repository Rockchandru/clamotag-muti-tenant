package com.tamsen.rfidreport.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;
import org.springframework.data.domain.Page;

import java.util.List;

    /**
     * Pagination envelope matching the standard defined in the spec:
     * {
     *   "content": [...],
     *   "totalElements": 1000,
     *   "totalPages": 50,
     *   "currentPage": 0,
     *   "pageSize": 20
     * }
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public class AssessmentPagedResponse<T> {

        private List<T> content;
        private long totalElements;
        private int totalPages;
        private int currentPage;
        private int pageSize;

        public static <T> AssessmentPagedResponse<T> of(Page<T> page) {
            return AssessmentPagedResponse.<T>builder()
                    .content(page.getContent())
                    .totalElements(page.getTotalElements())
                    .totalPages(page.getTotalPages())
                    .currentPage(page.getNumber())
                    .pageSize(page.getSize())
                    .build();
        }
    }


