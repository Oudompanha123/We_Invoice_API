package com.spring.app.util;

import com.spring.app.exception.BusinessException;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Parses the web UI's sort_columns parameter: "columnId:asc,otherId:desc".
 * Only whitelisted column ids are accepted, so callers cannot sort on arbitrary fields.
 */
public final class SortUtils {

    private SortUtils() {
    }

    public static Sort parse(String sortColumns, Map<String, String> allowed, Sort defaultSort) {
        if (!StringUtils.hasText(sortColumns)) {
            return defaultSort;
        }
        List<Sort.Order> orders = new ArrayList<>();
        for (String part : sortColumns.split(",")) {
            if (!StringUtils.hasText(part)) continue;
            String[] keyDir = part.trim().split(":", 2);
            String property = allowed.get(keyDir[0].trim());
            if (property == null) {
                throw new BusinessException("Cannot sort by '" + keyDir[0].trim() + "'", "INVALID_SORT");
            }
            boolean asc = keyDir.length > 1 && "asc".equalsIgnoreCase(keyDir[1].trim());
            orders.add(asc ? Sort.Order.asc(property) : Sort.Order.desc(property));
        }
        return orders.isEmpty() ? defaultSort : Sort.by(orders).and(defaultSort);
    }
}
