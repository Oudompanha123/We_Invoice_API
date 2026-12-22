package com.spring.app.util;

import com.spring.app.exception.BusinessException;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Parsing for the web UI's list query parameters. */
public final class PageParams {

    public static final int MIN_PAGE_SIZE = 1;
    public static final int MAX_PAGE_SIZE = 100;

    private static final DateTimeFormatter BASIC = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private PageParams() {
    }

    public static int pageNumber(Integer pageNumber) {
        return pageNumber == null || pageNumber < 0 ? 0 : pageNumber;
    }

    public static int pageSize(Integer pageSize) {
        if (pageSize == null) return 10;
        return Math.max(MIN_PAGE_SIZE, Math.min(MAX_PAGE_SIZE, pageSize));
    }

    /** Accepts yyyy-MM-dd and yyyyMMdd (the UI's date picker uses both). */
    public static LocalDate date(String value, String paramName) {
        if (!StringUtils.hasText(value)) return null;
        String v = value.trim();
        try {
            return v.length() == 8 && !v.contains("-") ? LocalDate.parse(v, BASIC) : LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            throw new BusinessException(paramName + " must be a date in yyyy-MM-dd format", "INVALID_PARAMETER");
        }
    }

    /** Optional numeric id sent as a string; "" means "all". */
    public static Long optionalId(String value, String paramName) {
        if (!StringUtils.hasText(value)) return null;
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(paramName + " must be a number", "INVALID_PARAMETER");
        }
    }

    /** Escapes LIKE wildcards and lower-cases, for a "contains" search. */
    public static String likePattern(String search) {
        String escaped = search.trim().toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
