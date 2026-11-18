# src/main/java/com/erg/ergspringboot/reporting/internal/ReportWorker.java

- ReportWorker · class · L24-L212 — @Service @ConditionalOnProperty(prefix = "erg.reporting.worker", name = "enabled", havingValue = "true", matchIfMissing = true) public class ReportWorker
- ReportWorker · method · L37-L45 — public ReportWorker( ReportJobRepository repository, QuizReportService quizReportService, PlatformTransactionManager transactionManager )
- scheduledRun · method · L47-L48 — @Scheduled(fixedDelayString = "${erg.reporting.worker.fixed-delay-ms:5000}") public void scheduledRun()
- runDueBatch · method · L50-L73 — public int runDueBatch()
- process · method · L75-L125 — private void process(ReportJob job)
- updateProgress · method · L127-L132 — private void updateProgress(String id, int progress)
- toStudentMap · method · L134-L148 — private Map<String, Object> toStudentMap( com.erg.ergspringboot.common.response.quiz.QuizReportResponses.StudentProgressRow row )
- filter · method · L150-L158 — private AssignmentProgressFilter filter(ReportJob job)
- offset · method · L160-L163 — private OffsetDateTime offset(Object value)
- zone · method · L165-L169 — private ZoneId zone(String value)
- text · method · L171-L171 — private String text(Object value)
- defaultFilter · method · L173-L176 — private boolean defaultFilter(AssignmentProgressFilter filter)
- csv · method · L178-L192 — private String csv(List<Map<String, Object>> students)
- csvCell · method · L194-L198 — private String csvCell(Object value)
- transition · method · L200-L211 — private void transition(String id, String state, int progress, Map<String, Object> result, String error)
