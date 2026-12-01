INSERT INTO question_types (id, label, authoring_type, runtime_kind, grading_policy, is_auto_gradable, sort_order)
VALUES ('judgement_matrix', 'Judgement matrix', 'judgement-matrix', 'judgement_matrix', 'auto', true, 135)
ON CONFLICT (id) DO NOTHING;
