package com.erg.ergspringboot.ams.internal;

import com.erg.ergspringboot.ams.AmsException;
import com.erg.ergspringboot.ams.AmsViews.Task;
import com.erg.ergspringboot.ams.persistence.AmsTask;
import com.erg.ergspringboot.ams.persistence.AmsTaskRepository;
import com.erg.ergspringboot.users.persistence.organization.EducationUnitRepository;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The work list. Incidents, movements to install and audit rounds open their own task (one per kind and reference, so
 * a resent command opens nothing new) and close it when they finish.
 */
@Service
public class TaskService {

    private static final String[] STATUSES = {"todo", "doing", "done"};

    private final AmsTaskRepository tasks;
    private final EducationUnitRepository schools;

    TaskService(AmsTaskRepository tasks, EducationUnitRepository schools) {
        this.tasks = tasks;
        this.schools = schools;
    }

    @Transactional(readOnly = true)
    public List<Task> list(Actor actor) {
        Map<String, String> names = new HashMap<>();
        schools.findByTenantIdOrderByNameAsc(actor.tenantId()).forEach(s -> names.put(s.getId(), s.getName()));
        return tasks.findTop500ByTenantIdOrderByStatusDescDueAtAscCreatedAtDesc(actor.tenantId()).stream()
                .sorted(Comparator.comparingInt((AmsTask t) -> rank(t.getStatus()))
                        .thenComparing(AmsTask::getDueAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(t -> new Task(t.getId(), t.getKind(), t.getTitle(), names.get(t.getSchoolId()), t.getDueAt(),
                        t.getStatus(), t.getRefId())).toList();
    }

    @Transactional
    public Task patch(Actor actor, String id, String status) {
        AmsTask task = tasks.findByIdAndTenantId(id, actor.tenantId())
                .orElseThrow(() -> AmsException.notFound("AMS_TASK_NOT_FOUND", "Không tìm thấy công việc"));
        task.setStatus(Wire.of(status, STATUSES));
        tasks.save(task);
        String school = task.getSchoolId() == null ? null
                : schools.findByIdAndTenantId(task.getSchoolId(), actor.tenantId()).map(s -> s.getName()).orElse(null);
        return new Task(task.getId(), task.getKind(), task.getTitle(), school, task.getDueAt(), task.getStatus(), task.getRefId());
    }

    void open(Actor actor, String kind, String title, String schoolId, OffsetDateTime dueAt, String refId) {
        if (tasks.findByTenantIdAndKindAndRefId(actor.tenantId(), kind, refId).isPresent()) return;
        AmsTask task = new AmsTask();
        task.setTenantId(actor.tenantId());
        task.setKind(kind);
        task.setTitle(title.length() > 500 ? title.substring(0, 500) : title);
        task.setSchoolId(schoolId);
        task.setDueAt(dueAt);
        task.setStatus("todo");
        task.setRefId(refId);
        tasks.save(task);
    }

    void close(String tenantId, String kind, String refId) {
        tasks.findByTenantIdAndKindAndRefId(tenantId, kind, refId).ifPresent(t -> {
            t.setStatus("done");
            tasks.save(t);
        });
    }

    private static int rank(String status) {
        return switch (status) {
            case "todo" -> 0;
            case "doing" -> 1;
            default -> 2;
        };
    }
}
