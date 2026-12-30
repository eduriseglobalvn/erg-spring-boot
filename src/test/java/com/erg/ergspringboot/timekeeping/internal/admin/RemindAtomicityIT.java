package com.erg.ergspringboot.timekeeping.internal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.notifications.NotificationResponses.AdminSendResponse;
import com.erg.ergspringboot.timekeeping.internal.SchoolScope;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A reminder and its history row land together or not at all; needs real commits, so no test transaction. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RemindAtomicityIT extends AdminITBase {

    @Autowired TodayDashboardService dashboard;
    @MockitoSpyBean AdminSupport support;

    private final String tenant = "t615-" + UUID.randomUUID().toString().substring(0, 8);
    private final String school = tenant + "-s";
    private final String first = tenant + "-a";
    private final String second = tenant + "-b";

    @AfterEach
    void cleanUp() {
        transactions.executeWithoutResult(status -> delete());
    }

    private void delete() {
        for (String table : List.of("tk_audit_log", "tk_holidays", "tk_shifts")) {
            jdbc.update("delete from " + table + " where tenant_id = ?", tenant);
        }
        for (String user : List.of(first, second)) {
            jdbc.update("delete from user_roles where user_id = ?", user);
            jdbc.update("delete from user_access_scopes where user_id = ?", user);
            jdbc.update("delete from users where id = ?", user);
        }
        jdbc.update("delete from education_units where id = ?", school);
    }

    @Test
    void aReminderWhoseHistoryFailsIsNotSentAndCanBeRetried() {
        transactions.executeWithoutResult(status -> seedTwoTeachers());
        // stands in for the notification rows: like the real send(), it joins the caller's transaction or commits
        when(notifications.send(eq(tenant), any(), any())).thenAnswer(call -> transactions.execute(status -> {
            jdbc.update("insert into tk_holidays (id, tenant_id, holiday_date, name) values (?, ?, date '2020-01-01' + ?, 'x')",
                    UUID.randomUUID().toString(), tenant, sentRows());
            return new AdminSendResponse("n", 1, 0);
        }));
        doThrow(new IllegalStateException("history down")).doCallRealMethod()
                .when(support).audit(eq(tenant), any(), eq("REMIND_PUNCH"), any(), any(), any());

        var failed = dashboard.remind(tenant, SchoolScope.TENANT, "admin", List.of(first, second), "k1");

        assertThat(failed.sent()).isEqualTo(1); // the failure of one person does not stop the other
        assertThat(sentRows()).isEqualTo(1);
        assertThat(historyRows()).isEqualTo(1);

        var retried = dashboard.remind(tenant, SchoolScope.TENANT, "admin", List.of(first, second), "k1");

        assertThat(retried.sent()).isEqualTo(2);
        assertThat(sentRows()).isEqualTo(2);
        assertThat(historyRows()).isEqualTo(2);
    }

    private void seedTwoTeachers() {
        jdbc.update("insert into education_units (id, tenant_id, name, slug, type, status, created_at, updated_at)"
                + " values (?, ?, ?, ?, 'school', 'active', now(), now())", school, tenant, school, school);
        jdbc.update("insert into tk_shifts (id, tenant_id, school_id, name, start_time, end_time, work_units, weekdays,"
                + " created_at) values (?, ?, ?, 'Ca sáng', '07:30', '11:30', 1.0, '{1,2,3,4,5}', '2020-01-01')",
                tenant, tenant, school);
        teacher(tenant, first, school, "A");
        teacher(tenant, second, school, "B");
    }

    private int sentRows() {
        return jdbc.queryForObject("select count(*) from tk_holidays where tenant_id = ?", Integer.class, tenant);
    }

    private int historyRows() {
        return jdbc.queryForObject("select count(*) from tk_audit_log where tenant_id = ?", Integer.class, tenant);
    }
}
