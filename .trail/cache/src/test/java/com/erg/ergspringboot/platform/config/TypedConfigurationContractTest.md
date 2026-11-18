# src/test/java/com/erg/ergspringboot/platform/config/TypedConfigurationContractTest.java

- TypedConfigurationContractTest · class · L18-L141 — class TypedConfigurationContractTest
- bindsBackwardCompatibleDefaults · method · L23-L55 — @Test void bindsBackwardCompatibleDefaults()
- rejectsInvalidReadConcurrency · method · L57-L63 — @Test void rejectsInvalidReadConcurrency()
- rejectsInvalidEventBounds · method · L65-L71 — @Test void rejectsInvalidEventBounds()
- rejectsInvalidCorsAndBffTenantSettings · method · L73-L80 — @Test void rejectsInvalidCorsAndBffTenantSettings()
- migratedNamespacesHaveNoRawValueInjectionAndDeadFlagsAreGone · method · L82-L118 — @Test void migratedNamespacesHaveNoRawValueInjectionAndDeadFlagsAreGone() throws Exception
- configurationPropertiesAreNativeDiscoverableTypes · method · L120-L130 — @Test void configurationPropertiesAreNativeDiscoverableTypes()
- TypedConfiguration · class · L132-L140 — @Configuration(proxyBeanMethods = false) @EnableConfigurationProperties({ ErgReadExecutorProperties.class, ErgModuleEventsProperties.class, ErgHttpProperties.class, ErgAuthProperties.class }) static class TypedConfiguration
