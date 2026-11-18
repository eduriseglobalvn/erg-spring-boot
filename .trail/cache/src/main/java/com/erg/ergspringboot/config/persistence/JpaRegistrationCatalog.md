# src/main/java/com/erg/ergspringboot/config/persistence/JpaRegistrationCatalog.java

- JpaRegistrationCatalog · class · L13-L115 — public final class JpaRegistrationCatalog
- JpaRegistrationCatalog · method · L37-L38 — private JpaRegistrationCatalog()
- modules · method · L40-L42 — public static List<Module> modules()
- enabledEntityPackages · method · L44-L49 — public static List<String> enabledEntityPackages()
- entityScanPackages · method · L56-L61 — public static List<String> entityScanPackages()
- isManagedEntityClass · method · L68-L70 — public static boolean isManagedEntityClass(String className)
- dormantEntityPackages · method · L72-L77 — public static Set<String> dormantEntityPackages()
- Module · struct · L79-L96 — public record Module( String name, String modelPackage, String repositoryPackage, boolean enabled, int entityCount, int repositoryCount, Set<String> explicitlyManagedEntityClasses )
- manages · method · L92-L95 — private boolean manages(String className)
- owned · method · L99-L102 — private static Module owned(String name, String owner, int entities, int repositories)
- owned · method · L105-L108 — private static Module owned(String name, int entities, int repositories)
- ownedPartiallyManaged · method · L111-L114 — private static Module ownedPartiallyManaged(String name, int entities, int repositories, String... classes)
