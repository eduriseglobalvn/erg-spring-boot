# src/main/java/com/erg/ergspringboot/service/support/ModuleWorkflowService.java

- ModuleWorkflowService · class · L14-L131 — @Service @org.springframework.context.annotation.Profile("prototype") public class ModuleWorkflowService
- ModuleWorkflowService · method · L21-L23 — public ModuleWorkflowService(ProcessLocalStatePolicy statePolicy)
- list · method · L25-L28 — public List<Map<String, Object>> list(String module, String type)
- get · method · L30-L33 — public Map<String, Object> get(String module, String type, String id)
- create · method · L35-L44 — public Map<String, Object> create(String module, String type, Map<String, Object> body)
- update · method · L46-L55 — public Map<String, Object> update(String module, String type, String id, Map<String, Object> body)
- mark · method · L57-L64 — public Map<String, Object> mark(String module, String type, String id, String status)
- delete · method · L66-L70 — public Map<String, Object> delete(String module, String type, String id)
- accepted · method · L72-L81 — public Map<String, Object> accepted(String module, String operation, Map<String, Object> body)
- status · method · L83-L92 — public Map<String, Object> status(String module, String operation)
- job · method · L94-L104 — public Map<String, Object> job(String module, String operation, Map<String, Object> body)
- checklist · method · L106-L113 — public Map<String, Object> checklist(String module, List<String> items)
- base · method · L115-L122 — private Map<String, Object> base(String module, String type, String id)
- store · method · L124-L126 — private Map<String, Map<String, Object>> store(String module, String type)
- now · method · L128-L130 — private String now()
