package com.sacumen.roombook.common.error;

import java.util.Set;
import java.util.TreeSet;
import org.springframework.data.domain.Sort;

/** A ?sort= property the endpoint does not allow. Mapped to 400. */
public class InvalidSortException extends RuntimeException {

    public InvalidSortException(String message) {
        super(message);
    }

    /**
     * Rejects any sort property outside {@code allowed}. Without this, an unknown property (or Swagger UI's
     * placeholder ["string"]) reaches the JPA query and fails there as a 500.
     */
    public static void requireAllowed(Sort sort, Set<String> allowed) {
        for (Sort.Order order : sort) {
            if (!allowed.contains(order.getProperty())) {
                throw new InvalidSortException("Cannot sort by '" + order.getProperty()
                        + "'. Allowed: " + String.join(", ", new TreeSet<>(allowed)));
            }
        }
    }
}
