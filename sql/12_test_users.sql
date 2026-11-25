-- ============================================================
-- 12_test_users.sql : 시연용 사용자 10명
--   - 권한은 일반 사용자(user). 관리자로 쓸 사람은 사용자 관리 화면에서 바꾼다
--   - 비밀번호는 회원가입과 같이 평문으로 저장한다 (모두 test1234!)
--   - 이미 같은 아이디가 있으면 건너뛴다 (여러 번 실행해도 된다)
--   - 상태 : 미적용
-- ============================================================

INSERT INTO T_USER (USER_ID, USER_NM, USER_PWD, AUTH_ID, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
VALUES
    ('mjpark',  '박민준', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('syoon',   '윤서연', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('jhchoi',  '최지훈', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('hyjung',  '정하윤', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('dhkang',  '강도현', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('sbcho',   '조수빈', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('yjlim',   '임예준', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('jwhan',   '한지우', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('hjoh',    '오현준', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'),
    ('ewshin',  '신은우', 'test1234!', 'user', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim')
ON CONFLICT (USER_ID) DO NOTHING;

-- 확인
SELECT USER_ID, USER_NM, AUTH_ID FROM T_USER
WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin')
ORDER BY USER_NM;

-- 지울 때 (프로젝트 사용자로 넣었으면 그쪽도 함께)
-- DELETE FROM T_PROJECT_USER WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin');
-- DELETE FROM T_USER         WHERE USER_ID IN ('mjpark', 'syoon', 'jhchoi', 'hyjung', 'dhkang', 'sbcho', 'yjlim', 'jwhan', 'hjoh', 'ewshin');
