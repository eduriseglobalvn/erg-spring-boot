# src/test/java/com/erg/ergspringboot/lcms/internal/quiz/support/JsonbSchemaMigratorTest.java

- JsonbSchemaMigratorTest · class · L10-L177 — class JsonbSchemaMigratorTest
- upgradesV1PayloadToLatestShape · method · L12-L39 — @Test void upgradesV1PayloadToLatestShape()
- treatsMissingVersionAsVersionOne · method · L41-L59 — @Test void treatsMissingVersionAsVersionOne()
- leavesCurrentVersionPayloadStampedAtTarget · method · L61-L75 — @Test void leavesCurrentVersionPayloadStampedAtTarget()
- passesThroughNull · method · L77-L84 — @Test void passesThroughNull()
- rejectsPayloadNewerThanTarget · method · L86-L98 — @Test void rejectsPayloadNewerThanTarget()
- safelyMarksFuturePayloadUnavailableWithBoundedMetricLabel · method · L100-L116 — @Test void safelyMarksFuturePayloadUnavailableWithBoundedMetricLabel()
- safelyClassifiesLegacyAndCurrentPayloads · method · L118-L135 — @Test void safelyClassifiesLegacyAndCurrentPayloads()
- safelyRejectsMalformedVersionWithoutBroadeningTheRead · method · L137-L147 — @Test void safelyRejectsMalformedVersionWithoutBroadeningTheRead()
- rejectsNonContiguousStepChain · method · L149-L157 — @Test void rejectsNonContiguousStepChain()
- doesNotMutateInputPayload · method · L159-L176 — @Test void doesNotMutateInputPayload()
