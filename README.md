# JSON Records

Load a JSON array into validated Java records. Bad elements are skipped and reported with a
reason; one broken record never fails the whole load.

```xml
<dependency>
    <groupId>io.github.msamanzhol42</groupId>
    <artifactId>json-records</artifactId>
    <version>1.0.0</version>
</dependency>
```

Requires Java 17+ and Jackson 3. Bean validation is optional: if you use it, add an
implementation such as Hibernate Validator. Logging goes through SLF4J.

## Usage

```java
record Product(@NotBlank String sku, @DecimalMin("0") BigDecimal price, @Min(0) int stock) {}

JsonRecords<Product> products = JsonRecords.of(Product.class)
        .validator(validator)        // optional: Jakarta Bean Validation
        .uniqueBy(Product::sku)      // optional: reject duplicates, first one wins
        .build();                    // immutable and thread-safe: build once, reuse

LoadResult<Product> result = products.load(Path.of("products.json"));

result.valid();      // List<Product>
result.rejected();   // List<RejectedRecord>
```

Given

```json
[
  {"sku": "P001", "price": 12.50, "stock": 3},
  {"sku": "P002", "price": 4.00,  "stock": -4},
  null,
  {"sku": "P001", "price": 9.99,  "stock": 1}
]
```

`valid()` holds P001, and `rejected()` holds:

| index | reason                                   |
|-------|------------------------------------------|
| 2     | stock must be greater than or equal to 0 |
| 3     | element is null                          |
| 4     | duplicate id P001                        |

Each `RejectedRecord` also carries `raw`, the element exactly as it was in the input, and
`message()`, which gives `"record 2: stock must be greater than or equal to 0"`.

### Inputs

```java
products.load(path);                    // UTF-8 file
products.load(inputStream, "upload");   // stream is left open
products.load(reader, "request body");  // reader is left open
products.loadString(json);
```

The array is read as a stream, one element at a time, so large inputs are never held in
memory as a whole.

### Errors

Only problems with the input as a whole throw `JsonRecordsException`: the input cannot be
read, it is not well-formed JSON, its root is not an array, or there is content after the array.

### Options

| Builder method          | Default                       | Effect |
|-------------------------|-------------------------------|--------|
| `mapper(JsonMapper)`    | `JsonMapper.builder().build()`| Base mapper whose settings are used; it is copied, never modified. |
| `validator(Validator)`  | none                          | Validate each record. |
| `uniqueBy(Function)`    | none                          | Reject records whose key was already seen. `null` keys are never duplicates. |
| `strictNumbers(boolean)`| `true`                        | Decimals stay exact (`BigDecimal`), and `2.5` is rejected for an `int` field instead of being truncated. Overrides those two settings of the mapper; pass `false` to keep the mapper's own. |

### Logging

Each rejected element is logged at DEBUG and a summary of each load at INFO.

## License

Apache License 2.0
