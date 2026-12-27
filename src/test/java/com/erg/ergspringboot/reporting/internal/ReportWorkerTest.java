package com.erg.ergspringboot.reporting.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.erg.ergspringboot.common.response.quiz.QuizReportResponses.AssignmentReportResponse;
import com.erg.ergspringboot.reporting.persistence.ReportJob;
import com.erg.ergspringboot.reporting.ReportJobPort;
import com.erg.ergspringboot.reporting.persistence.ReportJobRepository;
import com.erg.ergspringboot.reporting.quiz.QuizReportService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

@ExtendWith(MockitoExtension.class)
class ReportWorkerTest {
    @Mock private ReportJobRepository repository;
    @Mock private QuizReportService quizReportService;

    @Test
    void assignmentReportIsGeneratedOutsideRequestAndMarkedCompleted() {
        ReportJob job = job();
        when(repository.findDueForUpdate(any(), any(Integer.class))).thenReturn(List.of(job));
        when(repository.findById("job-1")).thenReturn(Optional.of(job));
        when(quizReportService.assignmentReport("tenant-a", "assignment-1", 0, 100))
                .thenReturn(new AssignmentReportResponse(
                        "assignment-1", 0, 0, 0, 0, 0, 0.0, List.of(), 0, 100, 1, false));

        ReportWorker worker = new ReportWorker(repository, quizReportService, new ImmediateTransactionManager());
        assertThat(worker.runDueBatch()).isEqualTo(1);
        assertThat(job.getStatus()).isEqualTo("completed");
        assertThat(job.getProgress()).isEqualTo(100);
        assertThat(job.getResultJson()).containsEntry("assignmentId", "assignment-1");
    }

    @Test
    void theCsvOpensInExcelWithVietnameseHeadersAndLocalTime() {
        String csv = ReportWorker.csv(List.of(
                Map.of("studentName", "Bùi Ánh", "status", "SUBMITTED", "answeredCount", 18, "totalQuestions", 20, "percentComplete", 90.0,
                        "score", 9.0, "passed", true, "submittedAt", "2026-12-25T17:30:00Z"),
                Map.of("studentName", "Lê Bình", "status", "not_started", "answeredCount", 0, "totalQuestions", 20)),
                java.time.ZoneId.of("Asia/Ho_Chi_Minh"));

        assertThat(csv).startsWith("\uFEFFHọ và tên,Trạng thái,");
        assertThat(csv).contains("\"Bùi Ánh\",\"Đã nộp\",\"18\",\"20\",\"90.0\",\"9.0\",\"Có\",\"26/12/2026 00:30\"");
        assertThat(csv).contains("\"Lê Bình\",\"Chưa mở\",\"0\",\"20\",,,,\n");
    }

    @Test
    void oversizedAssignmentReportIsNotSilentlyMarkedCompletedWithTruncatedRows() {
        ReportJob job = job();
        when(repository.findDueForUpdate(any(), any(Integer.class))).thenReturn(List.of(job));
        when(repository.findById("job-1")).thenReturn(Optional.of(job));
        when(quizReportService.assignmentReport(any(), any(), any(Integer.class), any(Integer.class)))
                .thenAnswer(invocation -> new AssignmentReportResponse(
                        "assignment-1", 10_001, 0, 0, 10_001, 0, 0.0,
                        List.of(), invocation.getArgument(2), 100, 101, true));

        ReportWorker worker = new ReportWorker(repository, quizReportService, new ImmediateTransactionManager());
        worker.runDueBatch();

        assertThat(job.getStatus()).isNotEqualTo("completed");
        assertThat(job.getResultJson()).isNull();
        assertThat(job.getLastError()).contains("10,000");
    }

    private ReportJob job() {
        ReportJob job = new ReportJob();
        job.setId("job-1");
        job.setTenantId("tenant-a");
        job.setRequestedBy("teacher-1");
        job.setReportType(ReportJobPort.ASSIGNMENT_PROGRESS);
        job.setAggregateId("assignment-1");
        job.setStatus("queued");
        job.setAvailableAt(OffsetDateTime.now());
        job.setCreatedAt(OffsetDateTime.now());
        job.setRequestJson(Map.of("assignmentId", "assignment-1"));
        return job;
    }

    private static final class ImmediateTransactionManager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }
}
