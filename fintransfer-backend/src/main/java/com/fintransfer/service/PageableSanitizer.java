package com.fintransfer.service;

import java.util.Set;

import com.fintransfer.exception.InvalidRequestException;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Whitelists sortable properties (an unknown property would otherwise surface as a 500) and appends the id
 * as a tie-breaker so pages stay stable when many rows share the same sort value.
 */
public final class PageableSanitizer {

    private PageableSanitizer() {
    }

    public static Pageable sanitize(Pageable pageable, Set<String> allowedProperties, Sort defaultSort) {
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort() : defaultSort;
        for (Sort.Order order : sort) {
            if (!allowedProperties.contains(order.getProperty())) {
                throw new InvalidRequestException("Cannot sort by '" + order.getProperty()
                        + "'. Allowed properties: " + String.join(", ", allowedProperties.stream().sorted().toList()));
            }
        }
        if (sort.getOrderFor("id") == null) {
            sort = sort.and(Sort.by(sort.iterator().next().getDirection(), "id"));
        }
        int page = pageable.isPaged() ? pageable.getPageNumber() : 0;
        int size = pageable.isPaged() ? pageable.getPageSize() : 20;
        return PageRequest.of(page, size, sort);
    }
}
