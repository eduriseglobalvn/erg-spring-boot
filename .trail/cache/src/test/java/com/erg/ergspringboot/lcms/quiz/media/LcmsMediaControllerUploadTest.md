# src/test/java/com/erg/ergspringboot/lcms/quiz/media/LcmsMediaControllerUploadTest.java

- LcmsMediaControllerUploadTest · class · L31-L184 — class LcmsMediaControllerUploadTest
- setUp · method · L43-L48 — @BeforeEach void setUp()
- operationsFor · method · L50-L67 — private static LcmsOperations operationsFor(LocalMediaStorageAdapter storage)
- storesBytesWhenSignatureTenantAndChecksumAllMatch · method · L69-L80 — @Test void storesBytesWhenSignatureTenantAndChecksumAllMatch() throws Exception
- rejectsTamperedSignature · method · L82-L92 — @Test void rejectsTamperedSignature()
- rejectsExpiredUrl · method · L94-L109 — @Test void rejectsExpiredUrl()
- rejectsCrossTenantReuseOfAnotherTenantsSignedUrl · method · L111-L121 — @Test void rejectsCrossTenantReuseOfAnotherTenantsSignedUrl()
- rejectsChecksumMismatchBetweenSignedKeyAndUploadedBytes · method · L123-L134 — @Test void rejectsChecksumMismatchBetweenSignedKeyAndUploadedBytes()
- rejectsOversizeUploadBeforeStorage · method · L136-L146 — @Test void rejectsOversizeUploadBeforeStorage()
- storageFailureSurfacesAsServerErrorInsteadOfInvalidSignature · method · L148-L159 — @Test void storageFailureSurfacesAsServerErrorInsteadOfInvalidSignature() throws Exception
- upload · method · L161-L163 — private ResponseEntity<Void> upload(String url, String tenantId, String mimeType, byte[] bytes) throws java.io.IOException
- upload · method · L165-L175 — private ResponseEntity<Void> upload( LcmsMediaController target, String url, String tenantId, String mimeType, byte[] bytes) throws java.io.IOException
- sha256 · method · L177-L183 — private static String sha256(byte[] bytes)
