# src/main/java/com/erg/ergspringboot/service/documents/DocumentService.java

- DocumentService · class · L13-L102 — @Service @org.springframework.context.annotation.Profile("prototype") public class DocumentService
- DocumentService · method · L21-L24 — public DocumentService(StoragePolicyService storagePolicyService, ProcessLocalStatePolicy statePolicy)
- upload · method · L26-L47 — public Map<String, Object> upload(Map<String, Object> body, String uploadedBy, String tenantId)
- list · method · L49-L52 — public List<Map<String, Object>> list()
- get · method · L54-L57 — public Map<String, Object> get(String id)
- file · method · L59-L68 — public Map<String, Object> file(String id)
- update · method · L70-L77 — public Map<String, Object> update(String id, Map<String, Object> body)
- delete · method · L79-L83 — public Map<String, Object> delete(String id)
- value · method · L85-L90 — private String value(Map<String, Object> body, String key, String fallback)
- longValue · method · L92-L101 — private long longValue(Map<String, Object> body, String key, long fallback)
