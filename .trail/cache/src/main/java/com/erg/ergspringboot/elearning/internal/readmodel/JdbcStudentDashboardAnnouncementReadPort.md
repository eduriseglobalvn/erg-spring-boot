# src/main/java/com/erg/ergspringboot/elearning/internal/readmodel/JdbcStudentDashboardAnnouncementReadPort.java

- JdbcStudentDashboardAnnouncementReadPort · class · L8-L40 — @Repository public class JdbcStudentDashboardAnnouncementReadPort implements StudentDashboardAnnouncementReadPort
- JdbcStudentDashboardAnnouncementReadPort · method · L13-L15 — public JdbcStudentDashboardAnnouncementReadPort(JdbcTemplate jdbc)
- findStudentDashboardAnnouncements · method · L17-L39 — @Override public List<AnnouncementCardProjection> findStudentDashboardAnnouncements( String tenantId, String studentId, String schoolId, String academicClassId, int limit )
