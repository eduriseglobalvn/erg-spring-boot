# src/main/java/com/erg/ergspringboot/service/cms/CmsService.java

- CmsService · class · L12-L96 — @Service @org.springframework.context.annotation.Profile("prototype") public class CmsService
- CmsService · method · L21-L23 — public CmsService(ProcessLocalStatePolicy statePolicy)
- list · method · L25-L28 — public List<Map<String, Object>> list(String type)
- get · method · L30-L33 — public Map<String, Object> get(String type, String id)
- bySlug · method · L35-L41 — public Map<String, Object> bySlug(String type, String slug)
- save · method · L43-L54 — public Map<String, Object> save(String type, Map<String, Object> body)
- update · method · L56-L63 — public Map<String, Object> update(String type, String id, Map<String, Object> body)
- mark · method · L65-L71 — public Map<String, Object> mark(String type, String id, String status)
- delete · method · L73-L77 — public Map<String, Object> delete(String type, String id)
- menuStructure · method · L79-L82 — public Map<String, Object> menuStructure()
- imageUpload · method · L84-L87 — public Map<String, Object> imageUpload(Map<String, Object> body)
- store · method · L89-L95 — private Map<String, Map<String, Object>> store(String type)
