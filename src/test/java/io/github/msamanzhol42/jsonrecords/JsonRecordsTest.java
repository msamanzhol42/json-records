package io.github.msamanzhol42.jsonrecords;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonRecordsTest {

    record Product(@NotBlank String sku, @NotNull @DecimalMin("0") BigDecimal price, @Min(0) int stock) {}

    static ValidatorFactory factory;
    static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static JsonRecords<Product> products() {
        return JsonRecords.of(Product.class).validator(validator).uniqueBy(Product::sku).build();
    }

    @Test
    void loadsValidRecords() {
        var r = products().loadString("""
                [{"sku":"P1","price":12.50,"stock":3},{"sku":"P2","price":0,"stock":0}]""");
        assertEquals(List.of(new Product("P1", new BigDecimal("12.50"), 3),
                             new Product("P2", BigDecimal.ZERO, 0)), r.valid());
        assertTrue(r.isClean());
    }

    @Test
    void skipsInvalidRecordsWithReason() {
        var r = products().loadString("""
                [{"sku":"P1","price":1,"stock":1},
                 {"sku":"","price":-1,"stock":-4},
                 {"sku":"P3","price":"abc","stock":1}]""");
        assertEquals(1, r.valid().size());
        assertEquals(2, r.rejected().size());

        RejectedRecord second = r.rejected().get(0);
        assertEquals(2, second.index());
        assertEquals("price must be greater than or equal to 0, sku must not be blank, "
                + "stock must be greater than or equal to 0", second.reason());
        assertTrue(second.message().startsWith("record 2: "));
        assertEquals("{\"sku\":\"\",\"price\":-1,\"stock\":-4}", second.raw());

        assertEquals(3, r.rejected().get(1).index());
    }

    @Test
    void nullElementIsRejectedNotThrown() {
        var r = products().loadString("[{\"sku\":\"P1\",\"price\":1,\"stock\":1}, null]");
        assertEquals(1, r.valid().size());
        assertEquals("element is null", r.rejected().get(0).reason());
        assertEquals("null", r.rejected().get(0).raw());
    }

    @Test
    void nonObjectElementIsRejected() {
        var r = products().loadString("[42, \"text\", [1]]");
        assertEquals(0, r.valid().size());
        assertEquals(3, r.rejected().size());
    }

    @Test
    void duplicatesFirstOneWins() {
        var r = products().loadString("""
                [{"sku":"P1","price":1,"stock":1},{"sku":"P1","price":2,"stock":2}]""");
        assertEquals(1, r.valid().size());
        assertEquals(new BigDecimal("1"), r.valid().get(0).price());
        assertEquals("duplicate id P1", r.rejected().get(0).reason());
    }

    @Test
    void invalidRecordDoesNotClaimItsId() {
        var r = products().loadString("""
                [{"sku":"P1","price":-1,"stock":1},{"sku":"P1","price":2,"stock":2}]""");
        assertEquals(1, r.valid().size());
        assertEquals(new BigDecimal("2"), r.valid().get(0).price());
    }

    @Test
    void withoutUniqueByDuplicatesAreKept() {
        var r = JsonRecords.of(Product.class).validator(validator).build().loadString("""
                [{"sku":"P1","price":1,"stock":1},{"sku":"P1","price":2,"stock":2}]""");
        assertEquals(2, r.valid().size());
    }

    @Test
    void withoutValidatorOnlyConversionIsChecked() {
        var r = JsonRecords.of(Product.class).build().loadString("[{\"sku\":\"\",\"price\":-1,\"stock\":-4}]");
        assertEquals(1, r.valid().size());
    }

    @Test
    void strictNumbersRejectFloatForInt() {
        var r = products().loadString("[{\"sku\":\"P1\",\"price\":1,\"stock\":2.5}]");
        assertEquals(0, r.valid().size());
        assertEquals(1, r.rejected().size());
    }

    @Test
    void strictNumbersCanBeTurnedOff() {
        var r = JsonRecords.of(Product.class).strictNumbers(false).build()
                .loadString("[{\"sku\":\"P1\",\"price\":1,\"stock\":2.5}]");
        assertEquals(2, r.valid().get(0).stock());
    }

    @Test
    void emptyArray() {
        var r = products().loadString("[]");
        assertTrue(r.valid().isEmpty());
        assertTrue(r.isClean());
    }

    @Test
    void rootNotArrayThrows() {
        var e = assertThrows(JsonRecordsException.class, () -> products().loadString("{\"sku\":\"P1\"}"));
        assertTrue(e.getMessage().contains("Expected a JSON array"));
    }

    @Test
    void malformedJsonThrows() {
        assertThrows(JsonRecordsException.class, () -> products().loadString("[{\"sku\":\"P1\""));
    }

    @Test
    void trailingContentThrows() {
        assertThrows(JsonRecordsException.class, () -> products().loadString("[] []"));
    }

    @Test
    void loadsFromFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("products.json");
        Files.writeString(file, "[{\"sku\":\"P1\",\"price\":1,\"stock\":1}]");
        assertEquals(1, products().load(file).valid().size());
    }

    @Test
    void missingFileThrows(@TempDir Path dir) {
        var e = assertThrows(JsonRecordsException.class, () -> products().load(dir.resolve("nope.json")));
        assertTrue(e.getMessage().contains("nope.json"));
    }

    @Test
    void loadsFromStreamAndLeavesItOpen() throws Exception {
        var closed = new boolean[1];
        InputStream in = new ByteArrayInputStream(
                "[{\"sku\":\"P1\",\"price\":1,\"stock\":1}]".getBytes(StandardCharsets.UTF_8)) {
            @Override public void close() { closed[0] = true; }
        };
        assertEquals(1, products().load(in, "test").valid().size());
        assertFalse(closed[0]);
    }

    @Test
    void resultListsAreUnmodifiable() {
        var r = products().loadString("[]");
        assertThrows(UnsupportedOperationException.class, () -> r.valid().add(null));
    }
}
