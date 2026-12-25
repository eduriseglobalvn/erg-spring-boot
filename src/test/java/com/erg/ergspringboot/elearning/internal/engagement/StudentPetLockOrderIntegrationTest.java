package com.erg.ergspringboot.elearning.internal.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.elearning.StudentEngagementResponses.StudentPetResponse;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup;
import com.erg.ergspringboot.lms.LmsStudentIdentityLookup.StudentIdentity;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Opening an egg must lock the PET row before the egg, like a hand-in does, or the two deadlock. Commits real rows: two connections. */
@ActiveProfiles("test")
@SpringBootTest
class StudentPetLockOrderIntegrationTest {

    private static final String TENANT = "tenant-pet-lock";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactions;

    @AfterEach
    void clean() {
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            for (String table : List.of("student_pet", "student_pet_egg", "student_pet_rest", "student_pet_species")) {
                jdbc.update("delete from " + table + " where tenant_id = ?", TENANT);
            }
        });
    }

    @Test
    void openEggWaitsForThePetRowWithoutHoldingTheEgg() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactions);
        // Both rows must be committed for the second connection to see them.
        tx.executeWithoutResult(s -> {
            jdbc.update("insert into student_pet (tenant_id, student_id, warmth, hatched_at, species) values (?, 's-1', 30, now(), 'sutu')", TENANT);
            jdbc.update("insert into student_pet_egg (id, tenant_id, student_id, element, rarity, need, warmth) values ('lock-egg', ?, 's-1', 'gio', 'C', 1, 1)",
                    TENANT);
        });
        LmsStudentIdentityLookup identities = mock(LmsStudentIdentityLookup.class);
        when(identities.byAuthUser(TENANT, "usr-1")).thenReturn(new StudentIdentity("s-1", "usr-1", null, null, "An", "active"));
        StudentPetService pets = new StudentPetService(identities, jdbc, Clock.systemUTC());

        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<StudentPetResponse> opened = tx.execute(handIn -> {
                jdbc.queryForList("select 1 from student_pet where tenant_id = ? for update", TENANT);
                Integer pid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                Future<StudentPetResponse> opening = pool.submit(() -> tx.execute(s -> pets.openEgg(TENANT, "usr-1", "lock-egg", null)));
                awaitBlockedBy(pid, opening);
                // nowait fails here when the opener already holds the egg: that is the deadlock.
                assertThat(jdbc.queryForList("select id from student_pet_egg where tenant_id = ? for update nowait", TENANT)).hasSize(1);
                return opening;
            });
            assertThat(opened.get(10, TimeUnit.SECONDS)).satisfies(pet -> {
                assertThat(pet.eggs()).isEmpty();
                assertThat(pet.restingPet()).isNotNull();
            });
        }
    }

    private void awaitBlockedBy(Integer pid, Future<?> opening) {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (jdbc.queryForObject("select count(*) from pg_locks where not granted and ? = any(pg_blocking_pids(pid))", Integer.class, pid) == 0) {
            if (opening.isDone()) throw new AssertionError("openEgg ended without waiting: " + opening);
            assertThat(Instant.now()).as("openEgg never waited for the PET row").isBefore(deadline);
            Thread.onSpinWait();
        }
    }
}
