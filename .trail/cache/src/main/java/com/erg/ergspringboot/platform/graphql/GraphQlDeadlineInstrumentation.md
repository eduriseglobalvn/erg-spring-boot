# src/main/java/com/erg/ergspringboot/platform/graphql/GraphQlDeadlineInstrumentation.java

- GraphQlDeadlineInstrumentation · class · L13-L76 — final class GraphQlDeadlineInstrumentation extends SimplePerformantInstrumentation
- GraphQlDeadlineInstrumentation · method · L20-L22 — GraphQlDeadlineInstrumentation(Duration timeout)
- GraphQlDeadlineInstrumentation · method · L24-L27 — GraphQlDeadlineInstrumentation(Duration timeout, LongSupplier nanoTime)
- createState · method · L29-L35 — @Override public InstrumentationState createState(InstrumentationCreateStateParameters parameters)
- instrumentDataFetcher · method · L37-L59 — @Override public DataFetcher<?> instrumentDataFetcher( DataFetcher<?> dataFetcher, InstrumentationFieldFetchParameters parameters, InstrumentationState state )
- assertWithinDeadline · method · L61-L65 — private void assertWithinDeadline(DeadlineState state)
- DeadlineState · struct · L67-L75 — private record DeadlineState(long deadlineNanos) implements InstrumentationState
- disabled · method · L68-L70 — private static DeadlineState disabled()
- isDisabled · method · L72-L74 — private boolean isDisabled()
