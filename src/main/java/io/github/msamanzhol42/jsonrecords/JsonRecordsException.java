package io.github.msamanzhol42.jsonrecords;

/**
 * Thrown when the input as a whole cannot be loaded: it cannot be read, is not well-formed JSON,
 * or its root is not a JSON array. Problems with individual records never throw; they are
 * reported in {@link LoadResult#rejected()}.
 */
public class JsonRecordsException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public JsonRecordsException(String message) {
        super(message);
    }

    public JsonRecordsException(String message, Throwable cause) {
        super(message, cause);
    }
}
