# src/test/java/com/erg/ergspringboot/exception/GlobalExceptionHandlerTest.java

- GlobalExceptionHandlerTest · class · L20-L224 — class GlobalExceptionHandlerTest
- handlesResourceNotFoundException · method · L24-L42 — @Test void handlesResourceNotFoundException()
- handlesUnexpectedException · method · L44-L59 — @Test void handlesUnexpectedException()
- rateLimitedAuthenticationResponseIncludesRetryAfter · method · L61-L70 — @Test void rateLimitedAuthenticationResponseIncludesRetryAfter()
- constraintViolationUsesValidationEnvelopeInsteadOfInternalServerError · method · L72-L95 — @Test void constraintViolationUsesValidationEnvelopeInsteadOfInternalServerError()
- missingRequestParameterUsesStableBadRequestEnvelope · method · L97-L111 — @Test void missingRequestParameterUsesStableBadRequestEnvelope()
- optimisticLockUsesStableConflictEnvelope · method · L113-L126 — @Test void optimisticLockUsesStableConflictEnvelope()
- uniqueConstraintUsesStableConflictEnvelopeWithoutLeakingSql · method · L128-L141 — @Test void uniqueConstraintUsesStableConflictEnvelopeWithoutLeakingSql()
- idempotencyIndexViolationUsesDistinctConflictCodeWithoutLeakingSql · method · L143-L162 — @Test void idempotencyIndexViolationUsesDistinctConflictCodeWithoutLeakingSql()
- ProbeController · class · L164-L181 — @org.springframework.web.bind.annotation.RestController static class ProbeController
- post · method · L166-L169 — @org.springframework.web.bind.annotation.PostMapping(value = "/probe", consumes = "application/json") String post(@org.springframework.web.bind.annotation.RequestBody java.util.Map<String, Object> body)
- get · method · L171-L175 — @org.springframework.web.bind.annotation.GetMapping("/probe/{id}") String get(@org.springframework.web.bind.annotation.PathVariable int id, @org.springframework.web.bind.annotation.RequestHeader("X-Probe") String probe)
- date · method · L177-L180 — @org.springframework.web.bind.annotation.GetMapping("/probe-date") String date()
- mvcProtocolErrorsKeepTheirStatusInsideTheApiEnvelope · method · L183-L205 — @Test void mvcProtocolErrorsKeepTheirStatusInsideTheApiEnvelope() throws Exception
- oversizedUploadMapsToPayloadTooLarge · method · L207-L215 — @Test void oversizedUploadMapsToPayloadTooLarge()
- errorCode · method · L217-L219 — private String errorCode(ResponseEntity<ApiResponse<Void>> response)
- errorFields · method · L221-L223 — private java.util.List<FieldErrorDetail> errorFields(ResponseEntity<ApiResponse<Void>> response)
