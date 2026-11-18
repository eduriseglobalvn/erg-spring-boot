# src/main/java/com/erg/ergspringboot/calendar/persistence/CalendarRoomRepository.java

- CalendarRoomRepository · interface · L9-L19 — public interface CalendarRoomRepository extends JpaRepository<CalendarRoom, String>
- findBySchoolIdAndNameIgnoreCase · method · L11-L11 — Optional<CalendarRoom> findBySchoolIdAndNameIgnoreCase(String schoolId, String name);
- findByTenantIdAndSchoolIdAndStatus · method · L13-L13 — List<CalendarRoom> findByTenantIdAndSchoolIdAndStatus(String tenantId, String schoolId, String status);
- findByTenantIdAndSchoolIdInAndStatus · method · L15-L15 — List<CalendarRoom> findByTenantIdAndSchoolIdInAndStatus(String tenantId, List<String> schoolIds, String status);
- findByTenantIdAndSchoolIdInAndStatus · method · L17-L18 — List<CalendarRoom> findByTenantIdAndSchoolIdInAndStatus( String tenantId, List<String> schoolIds, String status, Pageable pageable);
