-- ============================================================
-- 12_test_users.sql : 시연용 사용자 10명
--   - 권한은 일반 사용자(user). 관리자로 쓸 사람은 사용자 관리 화면에서 바꾼다
--   - 비밀번호는 BCrypt 해시로 저장한다 (pgcrypto crypt(bf), 23_user_pwd_bcrypt.sql 참고). 평문 값은 모두 test1234!
--   - 운영 DB 에는 넣지 않는다 (모두 같은 비밀번호)
--   - 이미 같은 아이디가 있으면 건너뛴다 (여러 번 실행해도 된다)
--   - 상태 : 미적용
-- ============================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO T_USER (USER_ID, USER_NM, USER_PWD, AUTH_ID, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
VALUES
    ('mjpark',  '박민준', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('syoon',   '윤서연', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('jhchoi',  '최지훈', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('hyjung',  '정하윤', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('dhkang',  '강도현', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('sbcho',   '조수빈', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('yjlim',   '임예준', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('jwhan',   '한지우', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('hjoh',    '오현준', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('ewshin',  '신은우', crypt('test1234!', gen_salt('bf', 10)), 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim')
ON CONFLICT (USER_ID) DO NOTHING;

-- 확인
SELECT USER_ID, USER_NM, AUTH_ID FROM T_USER
WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin')
ORDER BY USER_NM;

-- 지울 때 (프로젝트 사용자로 넣었으면 그쪽도 함께)
-- DELETE FROM T_PROJECT_USER WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin');
-- DELETE FROM T_USER         WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin');
