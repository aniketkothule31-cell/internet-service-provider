package com.isp.web;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Input checks shared by all forms. Each method returns an error message, or null when the value is valid. */
public final class Validation {
    private Validation() {}

    public static String name(String s) {
        if (s == null || s.isBlank()) return "Name is required.";
        if (s.trim().length() < 2) return "Name must be at least 2 characters.";
        if (s.length() > 100) return "Name is too long (max 100).";
        return null;
    }

    public static String phone(String s) {
        if (s == null || s.isBlank()) return "Contact is required.";
        if (!s.matches("\\d{10}")) return "Contact must be exactly 10 digits.";
        return null;
    }

    public static String positiveInt(String s, String field) {
        if (s == null || s.isBlank()) return field + " is required.";
        if (!s.matches("\\d{1,9}") || Integer.parseInt(s) <= 0) return field + " must be a positive whole number.";
        return null;
    }

    public static String date(String s, String field) {
        if (s == null || s.isBlank()) return field + " is required.";
        try {
            LocalDate.parse(s);
            return null;
        } catch (DateTimeParseException e) {
            return field + " must be a valid date in yyyy-mm-dd format.";
        }
    }
}
