package com.example.myapplication.util;

public final class InventoryNumberUtils {

    private InventoryNumberUtils() {
    }

    public static Integer parseInteger(String value) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Integer parsePositiveQuantity(String value) {
        Integer quantity = parseInteger(value);
        return quantity != null && quantity > 0 ? quantity : null;
    }

    public static Integer parseNonNegativeStock(String value) {
        Integer stock = parseInteger(value);
        return stock != null && stock >= 0 ? stock : null;
    }
}
