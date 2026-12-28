package com.erg.ergspringboot.lms.internal.classlog;

import com.erg.ergspringboot.exception.ApiException;
import org.springframework.http.HttpStatus;

/** Class-log failures with the stable codes of the contract (STALE_VERSION, MONTH_CLOSED, ...). */
public class LessonLogException extends ApiException {

    private LessonLogException(HttpStatus status, String code, String message) {
        super(status, code, status.getReasonPhrase(), message);
    }

    public static LessonLogException staleVersion() {
        return new LessonLogException(HttpStatus.CONFLICT, "STALE_VERSION", "The entry changed since it was read; reload and retry.");
    }

    public static LessonLogException staleAttendance() {
        return new LessonLogException(HttpStatus.CONFLICT, "STALE_ATTENDANCE",
                "The attendance of this period changed since it was read; reload and retry.");
    }

    public static LessonLogException monthClosed() {
        return new LessonLogException(HttpStatus.CONFLICT, "MONTH_CLOSED", "The month of this period is closed.");
    }

    public static LessonLogException weekLocked() {
        return new LessonLogException(HttpStatus.CONFLICT, "WEEK_LOCKED", "This week is confirmed and locked; ask an admin to reopen it.");
    }

    public static LessonLogException weekNotComplete() {
        return new LessonLogException(HttpStatus.CONFLICT, "WEEK_NOT_COMPLETE", "Every period of the week must be taught and logged first.");
    }

    public static LessonLogException weekNotLocked() {
        return new LessonLogException(HttpStatus.CONFLICT, "WEEK_NOT_LOCKED", "This week is not locked.");
    }

    public static LessonLogException noReopenRequest() {
        return new LessonLogException(HttpStatus.CONFLICT, "NO_REOPEN_REQUEST", "There is no open request for this week.");
    }

    public static LessonLogException periodNotHappened() {
        return new LessonLogException(HttpStatus.CONFLICT, "PERIOD_NOT_HAPPENED", "This period has not started yet.");
    }

    public static LessonLogException notTeacherOfPeriod() {
        return new LessonLogException(HttpStatus.FORBIDDEN, "NOT_TEACHER_OF_PERIOD", "You do not teach this period.");
    }

    public static LessonLogException actualPeriodOutOfRange(int max) {
        return new LessonLogException(HttpStatus.UNPROCESSABLE_ENTITY, "ACTUAL_PERIOD_OUT_OF_RANGE",
                "The actual period must be between 1 and " + max + ".");
    }
}
