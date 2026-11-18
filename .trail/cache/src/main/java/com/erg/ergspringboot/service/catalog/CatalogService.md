# src/main/java/com/erg/ergspringboot/service/catalog/CatalogService.java

- CatalogService · class · L12-L84 — @Service @org.springframework.context.annotation.Profile("prototype") public class CatalogService
- CatalogService · method · L22-L24 — public CatalogService(ProcessLocalStatePolicy statePolicy)
- list · method · L26-L29 — public List<Map<String, Object>> list(String type)
- get · method · L31-L34 — public Map<String, Object> get(String type, String id)
- findBySlug · method · L36-L42 — public Map<String, Object> findBySlug(String type, String slug)
- create · method · L44-L54 — public Map<String, Object> create(String type, Map<String, Object> body)
- update · method · L56-L63 — public Map<String, Object> update(String type, String id, Map<String, Object> body)
- delete · method · L65-L69 — public Map<String, Object> delete(String type, String id)
- schema · method · L71-L74 — public Map<String, Object> schema(String courseId)
- store · method · L76-L83 — private Map<String, Map<String, Object>> store(String type)
