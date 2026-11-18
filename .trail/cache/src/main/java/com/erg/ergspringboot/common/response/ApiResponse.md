# src/main/java/com/erg/ergspringboot/common/response/ApiResponse.java

- ApiResponse · struct · L10-L80 — public record ApiResponse<T>( int statusCode, String message, T data, @Schema(implementation = Object.class) TransportError errors, OffsetDateTime timestamp, String path, @JsonProperty("request_id") String requestId )
- success · method · L22-L30 — public static <T> ApiResponse<T> success( int statusCode, String message, T data, String path, String requestId )
- failure · method · L32-L37 — public static <T> ApiResponse<T> failure(int statusCode, ErrDetail error, String path, String requestId)
- conflict · method · L39-L43 — public static <T> ApiResponse<T> conflict(int statusCode, String message, ConflictPayload conflict, String path, String requestId)
- TransportError · interface · L46-L79 — public sealed interface TransportError permits TransportError.Code, TransportError.Fields, TransportError.Conflict
- Code · struct · L48-L54 — record Code(@JsonValue String value) implements TransportError
- Fields · struct · L56-L60 — record Fields(@JsonValue List<FieldErrorDetail> value) implements TransportError
- Conflict · struct · L62-L66 — record Conflict(@JsonValue ConflictPayload value) implements TransportError
- code · method · L68-L70 — static TransportError code(String code)
- fields · method · L72-L74 — static TransportError fields(List<FieldErrorDetail> fields)
- conflict · method · L76-L78 — static TransportError conflict(ConflictPayload conflict)
