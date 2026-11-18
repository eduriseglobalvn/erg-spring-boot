# src/test/java/com/erg/ergspringboot/lcms/internal/quiz/bundle/PortableQuizBundleServiceTest.java

- PortableQuizBundleServiceTest · class · L24-L240 — @ExtendWith(MockitoExtension.class) class PortableQuizBundleServiceTest
- service · method · L30-L32 — private PortableQuizBundleService service()
- version · method · L34-L45 — private QuizVersion version()
- pkg · method · L47-L66 — private QuizPackage pkg(String gradingMode)
- clientFirstBundleKeepsAnswerKeyForOfflineGrading · method · L68-L86 — @Test void clientFirstBundleKeepsAnswerKeyForOfflineGrading()
- serverAuthoritativeBundleStripsAnswerKey · method · L88-L103 — @Test void serverAuthoritativeBundleStripsAnswerKey()
- missingActiveVersionIsNotFound · method · L105-L112 — @Test void missingActiveVersionIsNotFound()
- serverAuthoritativeBundleRemovesNestedAnswerKeysAndCredentialMaterial · method · L114-L130 — @Test void serverAuthoritativeBundleRemovesNestedAnswerKeysAndCredentialMaterial()
- packageMetadataIsExposedForVerificationAndUpdateCaching · method · L132-L145 — @Test void packageMetadataIsExposedForVerificationAndUpdateCaching()
- signedSelfContainedPackageIsPortableReadyBeforeBinaryArtifactIsPublished · method · L147-L159 — @Test void signedSelfContainedPackageIsPortableReadyBeforeBinaryArtifactIsPublished()
- packageDependingOnRemoteQuestionMediaIsNotPortableReady · method · L161-L174 — @Test void packageDependingOnRemoteQuestionMediaIsNotPortableReady()
- metadataManifestOmitsPackagePayload · method · L176-L191 — @Test void metadataManifestOmitsPackagePayload()
- updateFeedExcludesCurrentVersionAndRequiresCompatibleRuntime · method · L193-L219 — @Test void updateFeedExcludesCurrentVersionAndRequiresCompatibleRuntime()
- updateFeedRejectsUnknownChannelAndIncompatibleRuntime · method · L221-L239 — @Test void updateFeedRejectsUnknownChannelAndIncompatibleRuntime()
