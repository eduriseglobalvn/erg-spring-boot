# src/test/java/com/erg/ergspringboot/lms/internal/attempt/PortableResultImportTest.java

- PortableResultImportTest · class · L32-L184 — class PortableResultImportTest
- setUp · method · L37-L70 — @BeforeEach void setUp()
- checksumMatchesTheClientCanonicalJsonByteForByte · method · L72-L83 — @Test void checksumMatchesTheClientCanonicalJsonByteForByte()
- importCreatesOneServerGradedAttemptAndKeepsClientTimesAsMetadata · method · L85-L102 — @Test void importCreatesOneServerGradedAttemptAndKeepsClientTimesAsMetadata()
- sameFileAgainReturnsTheExistingAttemptWithoutSavingTwice · method · L104-L119 — @Test void sameFileAgainReturnsTheExistingAttemptWithoutSavingTwice()
- tamperedBodyFailsTheChecksum · method · L121-L130 — @Test void tamperedBodyFailsTheChecksum()
- packageHashThatDiffersFromThePublishedPackageIsRejected · method · L132-L140 — @Test void packageHashThatDiffersFromThePublishedPackageIsRejected()
- anotherLearnersFileNeedsAReviewerPermission · method · L142-L149 — @Test void anotherLearnersFileNeedsAReviewerPermission()
- classCodeThatDoesNotMatchTheStudentsClassIsRejected · method · L151-L158 — @Test void classCodeThatDoesNotMatchTheStudentsClassIsRejected()
- body · method · L160-L175 — private Map<String, Object> body(Map<String, Object> answers)
- request · method · L177-L179 — private ImportPortableResultRequest request(Map<String, Object> body)
- access · method · L181-L183 — private UserAccessContext access(String userId)
