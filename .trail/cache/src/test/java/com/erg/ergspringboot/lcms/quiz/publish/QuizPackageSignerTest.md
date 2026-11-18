# src/test/java/com/erg/ergspringboot/lcms/quiz/publish/QuizPackageSignerTest.java

- QuizPackageSignerTest · class · L12-L82 — class QuizPackageSignerTest
- contentHashIsStableAndPrefixed · method · L16-L21 — @Test void contentHashIsStableAndPrefixed()
- contentHashChangesWithPayload · method · L23-L27 — @Test void contentHashChangesWithPayload()
- signIsDeterministicForSamePayloadAndKey · method · L29-L32 — @Test void signIsDeterministicForSamePayloadAndKey()
- signDiffersAcrossKeys · method · L34-L38 — @Test void signDiffersAcrossKeys()
- ed25519SignatureIsVerifiableWithPublishedPublicKey · method · L40-L58 — @Test void ed25519SignatureIsVerifiableWithPublishedPublicKey() throws Exception
- rotationSignsWithActiveKidAndStillVerifiesPackagesSignedWithTheOldKid · method · L60-L74 — @Test void rotationSignsWithActiveKidAndStillVerifiesPackagesSignedWithTheOldKid()
- verifyRejectsUnknownKid · method · L76-L81 — @Test void verifyRejectsUnknownKid()
