/**
 * JSON array to validated Java records, with bad records skipped and reported.
 *
 * @see io.github.msamanzhol42.jsonrecords.JsonRecords
 */
module io.github.msamanzhol42.jsonrecords {
    requires transitive tools.jackson.databind;
    requires transitive jakarta.validation;
    requires org.slf4j;

    exports io.github.msamanzhol42.jsonrecords;
}
