-- eduriseglobalvn/erg-system#584: the three company-wide times of the punch at the school, versioned with the policy.
-- Only the company row (school_id null) is read; a school row carries the defaults and nothing looks at them.
ALTER TABLE tk_policies
    ADD COLUMN school_in_opens_before_min integer NOT NULL DEFAULT 60
        CHECK (school_in_opens_before_min BETWEEN 5 AND 240),
    ADD COLUMN school_in_remind_before_min integer NOT NULL DEFAULT 30
        CHECK (school_in_remind_before_min >= 0),
    ADD COLUMN school_out_closes_after_min integer NOT NULL DEFAULT 60
        CHECK (school_out_closes_after_min BETWEEN 5 AND 240),
    ADD CONSTRAINT tk_policies_school_reminder_in_window
        CHECK (school_in_remind_before_min <= school_in_opens_before_min);
