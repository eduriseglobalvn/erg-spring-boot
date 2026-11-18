# src/main/java/com/erg/ergspringboot/platform/graphql/ErgGraphQlExceptionResolver.java

- ErgGraphQlExceptionResolver · class · L23-L94 — @Component public class ErgGraphQlExceptionResolver extends DataFetcherExceptionResolverAdapter
- resolveToSingleError · method · L28-L46 — @Override protected GraphQLError resolveToSingleError(Throwable exception, DataFetchingEnvironment environment)
- describe · method · L48-L74 — Descriptor describe(Throwable throwable, String requestId)
- unwrap · method · L76-L84 — private Throwable unwrap(Throwable throwable)
- Descriptor · struct · L86-L93 — record Descriptor( String code, String message, int status, ErrorClassification classification, List<FieldErrorDetail> details, boolean internal )
