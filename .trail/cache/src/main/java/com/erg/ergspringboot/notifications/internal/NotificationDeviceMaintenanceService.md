# src/main/java/com/erg/ergspringboot/notifications/internal/NotificationDeviceMaintenanceService.java

- NotificationDeviceMaintenanceService · class · L15-L83 — @Service public class NotificationDeviceMaintenanceService
- NotificationDeviceMaintenanceService · method · L23-L29 — public NotificationDeviceMaintenanceService( NotificationDeviceRegistrationRepository deviceRepository, NotificationPushProperties properties, NotificationMetrics metrics )
- NotificationDeviceMaintenanceService · method · L31-L39 — @Autowired public NotificationDeviceMaintenanceService( NotificationDeviceRegistrationRepository deviceRepository, NotificationPushProperties properties, NotificationMetrics metrics, ObjectProvider<ClusterJobLock> jobLock )
- NotificationDeviceMaintenanceService · method · L41-L51 — NotificationDeviceMaintenanceService( NotificationDeviceRegistrationRepository deviceRepository, NotificationPushProperties properties, NotificationMetrics metrics, ClusterJobLock jobLock )
- scheduledCleanup · method · L53-L66 — @Scheduled(cron = "${erg.notifications.push.stale-cleanup-cron:0 20 3 * * *}") public void scheduledCleanup()
- disableStaleDevices · method · L68-L82 — @Transactional public int disableStaleDevices()
