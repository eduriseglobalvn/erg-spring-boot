# src/main/java/com/erg/ergspringboot/platform/performance/RequestExecutionContext.java

- RequestExecutionContext · class · L7-L93 — public final class RequestExecutionContext
- RequestExecutionContext · method · L11-L12 — private RequestExecutionContext()
- open · method · L14-L18 — public static Scope open(String route)
- capture · method · L20-L22 — public static Carrier capture()
- attach · method · L24-L32 — public static Scope attach(Carrier carrier)
- incrementStatementCount · method · L34-L39 — public static void incrementStatementCount()
- currentSnapshot · method · L41-L44 — public static Snapshot currentSnapshot()
- Snapshot · struct · L46-L50 — public record Snapshot(String route, Instant startedAt, long statementCount)
- empty · method · L47-L49 — private static Snapshot empty()
- Carrier · class · L52-L58 — public static final class Carrier
- Carrier · method · L55-L57 — private Carrier(State state)
- Scope · class · L60-L80 — public static final class Scope implements AutoCloseable
- Scope · method · L64-L66 — private Scope(State previous)
- close · method · L68-L79 — @Override public void close()
- State · class · L82-L92 — private static final class State
- State · method · L87-L91 — private State(String route, Instant startedAt, long statementCount)
