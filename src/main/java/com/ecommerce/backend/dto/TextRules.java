package com.ecommerce.backend.dto;

final class TextRules {

    /** Unlike {@code @NotBlank}, also rejects names made only of non-breaking or zero-width spaces. */
    static final String VISIBLE = "(?s).*[^\\p{Z}\\p{C}].*";
    static final String VISIBLE_MESSAGE = "must not be blank";

    /** PostgreSQL cannot store null characters or unpaired surrogates. */
    static final String STORABLE = "[^\\x00\\p{Cs}]*";
    static final String STORABLE_MESSAGE = "must not contain null or invalid characters";

    private TextRules() {
    }
}
