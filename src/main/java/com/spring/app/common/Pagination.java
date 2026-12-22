package com.spring.app.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Page;

/**
 * Page metadata in the shape the web UI reads (types/api.ts Pagination).
 * Serialized as snake_case: current_page, total_pages, total_elements, ...
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Pagination {
    private boolean last;
    private boolean first;
    private boolean empty;
    private int size;
    /** 0-based, as the UI sends page_number */
    private int currentPage;
    private int totalPages;
    /** Number of elements on this page */
    private int currentTotalElements;
    private long totalElements;

    public Pagination(Page<?> page) {
        this.last = page.isLast();
        this.first = page.isFirst();
        this.empty = page.isEmpty();
        this.size = page.getSize();
        this.currentPage = page.getNumber();
        this.totalPages = page.getTotalPages();
        this.currentTotalElements = page.getNumberOfElements();
        this.totalElements = page.getTotalElements();
    }
}
