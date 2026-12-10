-- BUG-050: admin switch "Hiện trong Tự ôn" per curriculum topic. Default false (shown) keeps today's catalog on deploy.
ALTER TABLE curriculum_topics ADD COLUMN IF NOT EXISTS self_practice_hidden boolean NOT NULL DEFAULT false;
