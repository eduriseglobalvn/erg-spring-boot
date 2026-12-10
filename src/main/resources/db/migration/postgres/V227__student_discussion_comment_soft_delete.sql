-- A teacher deleting a student's comment keeps the row: everyone sees "Giáo viên đã xoá bình luận do vi phạm" in its place.
ALTER TABLE student_discussion_comments
    ADD COLUMN IF NOT EXISTS deleted_at timestamp with time zone,
    ADD COLUMN IF NOT EXISTS deleted_by varchar(36);
