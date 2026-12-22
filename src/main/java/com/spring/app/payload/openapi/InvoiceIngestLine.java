package com.spring.app.payload.openapi;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * One item line. description: first line is the item, following lines are details;
 * a line starting with "- " is shown as a bullet. amount defaults to quantity x unit_price - discount.
 */
public record InvoiceIngestLine(
        @NotBlank(message = "items[].description is required")
        @Size(max = 2000, message = "items[].description must not exceed 2000 characters")
        String description,

        @NotNull(message = "items[].quantity is required") @PositiveOrZero(message = "items[].quantity must not be negative")
        @Digits(integer = 15, fraction = 4, message = "items[].quantity allows at most 4 decimal places")
        BigDecimal quantity,

        @NotNull(message = "items[].unit_price is required") @PositiveOrZero(message = "items[].unit_price must not be negative")
        @Digits(integer = 15, fraction = 4, message = "items[].unit_price allows at most 4 decimal places")
        BigDecimal unitPrice,

        @PositiveOrZero(message = "items[].discount must not be negative")
        @Digits(integer = 17, fraction = 2, message = "items[].discount allows at most 2 decimal places")
        BigDecimal discount,

        @PositiveOrZero(message = "items[].amount must not be negative")
        @Digits(integer = 17, fraction = 2, message = "items[].amount allows at most 2 decimal places")
        BigDecimal amount
) {
}
