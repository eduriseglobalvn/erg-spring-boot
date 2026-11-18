# src/main/java/com/erg/ergspringboot/common/request/documents/DocumentRequests.java

- DocumentRequests · class · L8-L57 — public final class DocumentRequests
- DocumentRequests · method · L10-L10 — private DocumentRequests()
- UploadDocumentRequest · struct · L12-L32 — public record UploadDocumentRequest( @NotBlank(message = "Document name is required") @Size(max = 500, message = "Document name must not exceed 500 characters") String name, @NotBlank(message = "Document content is required") String content, Map<String, Object> metadata )
- toMap · method · L23-L31 — public Map<String, Object> toMap()
- UpdateDocumentRequest · struct · L34-L56 — public record UpdateDocumentRequest( @Size(max = 500, message = "Document name must not exceed 500 characters") String name, String content, Map<String, Object> metadata )
- toMap · method · L43-L55 — public Map<String, Object> toMap()
