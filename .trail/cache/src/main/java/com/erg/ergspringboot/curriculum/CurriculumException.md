# src/main/java/com/erg/ergspringboot/curriculum/CurriculumException.java

- CurriculumException · class · L6-L27 — public class CurriculumException extends ApiException
- CurriculumException · method · L8-L10 — private CurriculumException(HttpStatus status, String code, String message)
- badRequest · method · L12-L14 — public static CurriculumException badRequest(String code, String message)
- notFound · method · L16-L22 — public static CurriculumException notFound(String nodeType, String id)
- conflict · method · L24-L26 — public static CurriculumException conflict(String code, String message)
