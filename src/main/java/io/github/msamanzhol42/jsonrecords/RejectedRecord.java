package io.github.msamanzhol42.jsonrecords;

import java.util.Objects;

/**
 * An array element that was skipped.
 *
 * @param index  1-based position of the element in the array
 * @param reason why it was skipped, e.g. {@code "stock must be greater than or equal to 0"}
 * @param raw    the element as it appeared in the input, e.g. {@code {"sku":"P011","stock":-4}}
 */
public record RejectedRecord(int index, String reason, String raw) {

    public RejectedRecord {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(raw, "raw");
    }

    /** {@code "record N: reason"}, e.g. {@code "record 11: stock must be greater than or equal to 0"}. */
    public String message() {
        return "record " + index + ": " + reason;
    }
}
