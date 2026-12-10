-- BUG-034: "Bài tập ngoài KCT" — standalone packages (e.g. IC3) the training office builds outside the curriculum tree.
-- off_curriculum = true keeps the quiz out of KCT views and student self-practice; collection_label groups it in the
-- teacher's assign picker.
ALTER TABLE lms_quizzes ADD COLUMN IF NOT EXISTS off_curriculum boolean NOT NULL DEFAULT false;
ALTER TABLE lms_quizzes ADD COLUMN IF NOT EXISTS collection_label varchar(120);
