# src/main/java/com/erg/ergspringboot/controller/lcms/LcmsQuestionBankAuthoringController.java

- LcmsQuestionBankAuthoringController · class · L20-L79 — @RestController public class LcmsQuestionBankAuthoringController
- LcmsQuestionBankAuthoringController · method · L25-L27 — public LcmsQuestionBankAuthoringController(LcmsOperations lcms)
- create · method · L29-L41 — @PostMapping("/api/v1/lcms/questions") @LcmsQuestionCreate public ApiResponse<SaveQuestionResponse> create( @RequestBody SaveQuestionRequest body, HttpServletRequest request )
- update · method · L43-L56 — @PutMapping("/api/v1/lcms/questions/{questionId}") @LcmsQuestionUpdate public ApiResponse<SaveQuestionResponse> update( @PathVariable String questionId, @RequestBody SaveQuestionRequest body, HttpServletRequest request )
- delete · method · L58-L70 — @DeleteMapping("/api/v1/lcms/questions/{questionId}") @LcmsQuestionDelete public ApiResponse<DeleteQuestionResponse> delete( @PathVariable String questionId, HttpServletRequest request )
- ok · method · L72-L74 — private <T> ApiResponse<T> ok(String message, T data, HttpServletRequest request)
- requestId · method · L76-L78 — private String requestId(HttpServletRequest request)
