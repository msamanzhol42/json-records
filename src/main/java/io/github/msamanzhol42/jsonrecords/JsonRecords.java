package io.github.msamanzhol42.jsonrecords;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Loads a JSON array into records of type {@code T}. Each element is converted, validated with
 * Jakarta Bean Validation (if a {@link Validator} is given) and optionally checked for duplicate
 * ids. Elements that fail are skipped and reported in {@link LoadResult#rejected()}; they never
 * abort the load.
 *
 * <pre>{@code
 * JsonRecords<Product> products = JsonRecords.of(Product.class)
 *         .validator(validator)
 *         .uniqueBy(Product::sku)
 *         .build();
 *
 * LoadResult<Product> result = products.load(Path.of("products.json"));
 * }</pre>
 *
 * <p>The array is read as a stream, one element at a time, so large inputs are not held in
 * memory as a whole. Instances are immutable and thread-safe; build once and reuse.
 *
 * <p>Logging (SLF4J): each rejected element at DEBUG, a one-line summary per load at INFO.
 *
 * @param <T> record type
 */
public final class JsonRecords<T> {

    private static final Logger log = LoggerFactory.getLogger(JsonRecords.class);

    private final Class<T> type;
    private final JsonMapper mapper;
    private final Validator validator;               // may be null: no bean validation
    private final Function<? super T, ?> idOf;       // may be null: no duplicate check

    private JsonRecords(Builder<T> b) {
        this.type = b.type;
        this.validator = b.validator;
        this.idOf = b.idOf;
        var mb = b.mapper.rebuild()
                .disable(StreamReadFeature.AUTO_CLOSE_SOURCE);   // callers' streams stay open
        if (b.strictNumbers) {
            mb.enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)   // 12.50 stays exact
              .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);        // 2.5 is rejected, not truncated
        }
        this.mapper = mb.build();
    }

    /** Starts a builder for records of {@code type}, e.g. {@code Product.class}. */
    public static <T> Builder<T> of(Class<T> type) {
        return new Builder<>(type);
    }

    /** Loads a UTF-8 file. */
    public LoadResult<T> load(Path path) {
        Objects.requireNonNull(path, "path");
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return load(reader, path.toString());
        } catch (IOException e) {
            throw new JsonRecordsException("Cannot read " + path + ": " + e.getMessage(), e);
        }
    }

    /** Loads UTF-8 JSON from a stream. The stream is not closed. */
    public LoadResult<T> load(InputStream in, String sourceName) {
        Objects.requireNonNull(in, "in");
        return load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8), sourceName);
    }

    /** Loads JSON text, e.g. a request body. */
    public LoadResult<T> loadString(String json) {
        Objects.requireNonNull(json, "json");
        return load(new StringReader(json), "<string>");
    }

    /**
     * Loads JSON from a reader. The reader is not closed.
     *
     * @param sourceName used only in log and exception messages, e.g. a file name or URL
     * @throws JsonRecordsException if the input cannot be read, is not well-formed JSON,
     *                              or its root is not an array
     */
    public LoadResult<T> load(Reader reader, String sourceName) {
        Objects.requireNonNull(reader, "reader");
        String source = sourceName == null ? "<input>" : sourceName;

        List<T> valid = new ArrayList<>();
        List<RejectedRecord> rejected = new ArrayList<>();
        Set<Object> seen = new HashSet<>();

        try (JsonParser p = mapper.createParser(reader)) {
            if (p.nextToken() != JsonToken.START_ARRAY) {
                throw new JsonRecordsException("Expected a JSON array in " + source);
            }
            int index = 0;
            while (p.nextToken() != JsonToken.END_ARRAY) {
                index++;
                JsonNode node = p.readValueAsTree();   // one element; mapper.readTree(p) would demand end of input
                String reason = check(node, valid, seen);
                if (reason != null) {
                    RejectedRecord r = new RejectedRecord(index, reason, String.valueOf(node));
                    rejected.add(r);
                    log.debug("Skipping {} | {}", r.message(), r.raw());
                }
            }
            if (p.nextToken() != null) {
                throw new JsonRecordsException("Unexpected content after the array in " + source);
            }
        } catch (JacksonException e) {
            throw new JsonRecordsException("Cannot load " + source + ": " + e.getOriginalMessage(), e);
        }

        log.info("Loaded {} {} from {}, rejected {}", valid.size(), type.getSimpleName(), source, rejected.size());
        return new LoadResult<>(valid, rejected);
    }

    /** Adds the element to {@code valid} and returns null, or returns why it was rejected. */
    private String check(JsonNode node, List<T> valid, Set<Object> seen) {
        if (node == null || node.isNull()) {
            return "element is null";
        }
        T item;
        try {
            item = mapper.treeToValue(node, type);
        } catch (JacksonException e) {
            return e.getOriginalMessage();
        }
        if (item == null) {
            return "element is null";
        }
        if (validator != null) {
            String violations = validator.validate(item).stream()
                    .map(JsonRecords::describe)
                    .sorted()
                    .collect(Collectors.joining(", "));
            if (!violations.isEmpty()) {
                return violations;
            }
        }
        if (idOf != null) {
            Object id = idOf.apply(item);
            if (id != null && !seen.add(id)) {
                return "duplicate id " + id;
            }
        }
        valid.add(item);
        return null;
    }

    private static String describe(ConstraintViolation<?> v) {
        String path = v.getPropertyPath().toString();
        return path.isEmpty() ? v.getMessage() : path + " " + v.getMessage();
    }

    /** Configures a {@link JsonRecords}. */
    public static final class Builder<T> {

        private final Class<T> type;
        private JsonMapper mapper = JsonMapper.builder().build();
        private Validator validator;
        private Function<? super T, ?> idOf;
        private boolean strictNumbers = true;

        private Builder(Class<T> type) {
            this.type = Objects.requireNonNull(type, "type");
        }

        /**
         * Base mapper whose settings (modules, naming strategy, unknown-property handling, ...)
         * are used. It is copied, never modified. Default: {@code JsonMapper.builder().build()}.
         */
        public Builder<T> mapper(JsonMapper mapper) {
            this.mapper = Objects.requireNonNull(mapper, "mapper");
            return this;
        }

        /** Validator for Jakarta Bean Validation constraints. Default: none, records are not validated. */
        public Builder<T> validator(Validator validator) {
            this.validator = validator;
            return this;
        }

        /**
         * Rejects records whose id was already seen; the first one wins. Records whose id is
         * {@code null} are never treated as duplicates. Default: no duplicate check.
         *
         * @param idOf extracts the unique key, e.g. {@code Product::sku}
         */
        public Builder<T> uniqueBy(Function<? super T, ?> idOf) {
            this.idOf = idOf;
            return this;
        }

        /**
         * When {@code true} (the default), decimals are read as exact {@code BigDecimal} values
         * and a decimal such as {@code 2.5} is rejected for an integer field instead of being
         * truncated. This overrides those two settings of the given mapper. Pass {@code false}
         * to keep the mapper's own behaviour.
         */
        public Builder<T> strictNumbers(boolean strictNumbers) {
            this.strictNumbers = strictNumbers;
            return this;
        }

        public JsonRecords<T> build() {
            return new JsonRecords<>(this);
        }
    }
}
