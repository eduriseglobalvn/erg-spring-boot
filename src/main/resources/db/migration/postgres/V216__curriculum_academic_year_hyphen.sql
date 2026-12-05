-- The school setup screen sent the school year's display name ("2026–2027", en dash) as academicYear, while the
-- curriculum programs and the class log use "2026-2027". Rows stored with a dash were never found by the class log.
-- The API now stores the hyphen form (CurriculumController.canonicalYear); this rewrites the rows already there.
-- A scope that exists in both spellings would break the unique key: the dash copy is dropped, the hyphen one kept.
DELETE FROM curriculum_class_subject_allocations a
WHERE a.academic_year ~ '[‐-―−]'
  AND EXISTS (SELECT 1 FROM curriculum_class_subject_allocations b
              WHERE b.tenant_id = a.tenant_id AND b.school_id = a.school_id
                AND b.academic_class_id = a.academic_class_id AND b.subject_id = a.subject_id
                AND b.academic_year = regexp_replace(a.academic_year, '\s*[‐-―−]\s*', '-', 'g'));
UPDATE curriculum_class_subject_allocations
SET academic_year = regexp_replace(academic_year, '\s*[‐-―−]\s*', '-', 'g')
WHERE academic_year ~ '[‐-―−]';

DELETE FROM curriculum_teaching_plan_settings a
WHERE a.academic_year ~ '[‐-―−]'
  AND EXISTS (SELECT 1 FROM curriculum_teaching_plan_settings b
              WHERE b.tenant_id = a.tenant_id AND b.school_id = a.school_id AND b.subject_id = a.subject_id
                AND b.academic_year = regexp_replace(a.academic_year, '\s*[‐-―−]\s*', '-', 'g'));
UPDATE curriculum_teaching_plan_settings
SET academic_year = regexp_replace(academic_year, '\s*[‐-―−]\s*', '-', 'g')
WHERE academic_year ~ '[‐-―−]';
