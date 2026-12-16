-- ============================================================
-- seed-load-test.sql — Idempotent seed for 80-student load test
-- Creates:
--   - 1 class (id = 99, code = 'LOAD-TEST')
--   - 1 TA account (load-ta@leetkob.edu)
--   - 80 student accounts (load-stu-01@leetkob.edu .. load-stu-80@leetkob.edu)
--   - 1 lab (id = 99) with 1 test case, 1 Hard Rule (C1), and 1 Semantic Rule (C2)
-- ============================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Load-test class
INSERT INTO classes (id, code, name) VALUES
    (99, 'LOAD-TEST', 'CSC13114 — Load Test Class (80 Students)')
ON CONFLICT (id) DO NOTHING;

-- 2. Dedicated TA for load-test class
INSERT INTO users (email, password_hash, full_name, role) VALUES
    ('load-ta@leetkob.edu', crypt('LoadTa@123', gen_salt('bf', 10)), 'Load Test TA', 'ta')
ON CONFLICT (email) DO NOTHING;

INSERT INTO class_members (class_id, user_id, member_role)
SELECT 99, id, 'ta' FROM users WHERE email = 'load-ta@leetkob.edu'
ON CONFLICT (class_id, user_id) DO NOTHING;

INSERT INTO ta_classes (ta_id, class_id) VALUES
    ('load-ta@leetkob.edu', 99)
ON CONFLICT (ta_id, class_id) DO NOTHING;

-- 3. 80 distinct student accounts (load-stu-01 .. load-stu-80)
WITH student_nums AS (
    SELECT generate_series(1, 80) AS n
),
student_pwd AS (
    SELECT crypt('LoadTest@123', gen_salt('bf', 10)) AS pwd_hash
)
INSERT INTO users (email, password_hash, full_name, role)
SELECT
    'load-stu-' || lpad(n::text, 2, '0') || '@leetkob.edu',
    pwd_hash,
    'Load Student ' || lpad(n::text, 2, '0'),
    'student'
FROM student_nums, student_pwd
ON CONFLICT (email) DO NOTHING;

-- Enroll all 80 students into class 99
INSERT INTO class_members (class_id, user_id, member_role)
SELECT 99, u.id, 'student'
FROM users u
WHERE u.email LIKE 'load-stu-%@leetkob.edu'
ON CONFLICT (class_id, user_id) DO NOTHING;

-- 4. Load-test Lab (id = 99)
INSERT INTO labs (id, class_id, deadline, title, statement_md, cost_cap_usd) VALUES
    (
        99,
        99,
        '2026-12-31T23:59:59Z',
        'Load Test Lab: Sum of Two Integers',
        'Read two integers a and b from standard input and print a + b.',
        5.0000
    )
ON CONFLICT (id) DO NOTHING;

SELECT setval('labs_id_seq', COALESCE((SELECT MAX(id) FROM labs), 0) + 1, false);

-- 5. Test case for Lab 99 (idempotent check by lab_id + name)
INSERT INTO lab_tests (lab_id, name, input_data, expected_output, time_limit_ms, memory_limit_mb, is_sample, order_index)
SELECT 99, 'Sample 1', E'2 3\n', E'5\n', 2000, 256, TRUE, 1
WHERE NOT EXISTS (
    SELECT 1 FROM lab_tests WHERE lab_id = 99 AND name = 'Sample 1'
);

-- 6. 1 Hard Rule + 1 Semantic Rule for Lab 99
INSERT INTO lab_constraints (lab_id, constraint_id, constraint_type, description, deduction_tenths) VALUES
    (99, 'C1', 'hard', 'Do not use `goto` statements in your solution.', 20),
    (99, 'C2', 'semantic', 'Define and call a helper function to compute the sum instead of adding directly inside main.', 20)
ON CONFLICT (lab_id, constraint_id) DO NOTHING;
