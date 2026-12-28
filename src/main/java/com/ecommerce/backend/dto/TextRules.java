package com.ecommerce.backend.dto;

/** PostgreSQL cannot store U+0000 in text columns, so it is rejected during validation. */
final class TextRules {

    static final String NO_NULL_CHARACTER = "[^\\x00]*";
    static final String NO_NULL_CHARACTER_MESSAGE = "must not contain null characters";

    private TextRules() {
    }
}
