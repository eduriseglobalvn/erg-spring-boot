-- erg-system#555: regular (co huu) or visiting (thinh giang) teacher. The default makes every existing profile regular.
alter table employee_profiles
    add column teacher_type varchar(20) not null default 'REGULAR'
        constraint ck_employee_profiles_teacher_type check (teacher_type in ('REGULAR', 'VISITING'));
