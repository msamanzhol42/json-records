package io.github.msamanzhol42.jsonrecords;

import java.util.List;

/**
 * Outcome of a load. Both lists are unmodifiable and keep input order.
 *
 * @param valid    records that converted, passed validation and were not duplicates
 * @param rejected elements that were skipped, with the reason
 * @param <T>      record type
 */
public record LoadResult<T>(List<T> valid, List<RejectedRecord> rejected) {

    public LoadResult {
        valid = List.copyOf(valid);
        rejected = List.copyOf(rejected);
    }

    /** {@code true} if no element was rejected. */
    public boolean isClean() {
        return rejected.isEmpty();
    }
}
