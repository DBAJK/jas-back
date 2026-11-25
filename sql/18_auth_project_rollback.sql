-- ============================================================
-- 18_auth_project_rollback.sql : 18_auth_project.sql 되돌리기 (2026-11-24)
--   프로젝트 권한을 권한관리(T_AUTH)에 합치던 변경을 취소한다.
--   시스템 권한은 권한관리 · 사용자관리, 프로젝트 권한(MNGR · USER)은 공통코드 PRJ_AUTH + 프로젝트 상세로 나눠 둔다
--   - T_PROJECT_USER → T_AUTH FK 제거 (CK_PROJECT_USER_AUTH 체크 제약은 그대로)
--   - T_AUTH 의 MNGR · USER 행과 AUTH_SE 컬럼 제거 (그 권한을 받은 사용자 · 메뉴 권한은 없다)
--   - 공통코드 PRJ_AUTH 복구 (14_common_code.sql 과 같은 값)
--   상태 : 미적용 (백엔드 재시작 불필요)
-- ============================================================

BEGIN;

ALTER TABLE T_PROJECT_USER DROP CONSTRAINT IF EXISTS FK_PROJECT_USER_AUTH;

DELETE FROM T_AUTH WHERE AUTH_ID IN ('MNGR', 'USER') AND AUTH_SE = 'PROJECT';
ALTER TABLE T_AUTH DROP CONSTRAINT IF EXISTS CK_AUTH_SE;
ALTER TABLE T_AUTH DROP COLUMN IF EXISTS AUTH_SE;

INSERT INTO T_CODE (CODE_ID, CODE_NM, CODE_DC, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID) VALUES
    ('PRJ_AUTH', '프로젝트 권한', '프로젝트 접근 가능 사용자의 권한 (고정 값 : 이름 · 정렬만 변경)', NOW(), 'jgkim', NOW(), 'jgkim')
ON CONFLICT (CODE_ID) DO NOTHING;

INSERT INTO T_CODE_DTL (CODE_ID, DTL_CODE_ID, DTL_CODE_NM, DTL_CODE_DC, SORT_ORD, USE_YN, CREATR_ID, MDFR_ID) VALUES
    ('PRJ_AUTH', 'MNGR', '표준관리자', '표준 신청 승인 · 반려, 표준사전 바로 수정 · 가져오기', 1, 'Y', 'jgkim', 'jgkim'),
    ('PRJ_AUTH', 'USER', '사용자',     '조회 · 채팅 신청',                                   2, 'Y', 'jgkim', 'jgkim')
ON CONFLICT (CODE_ID, DTL_CODE_ID) DO NOTHING;

COMMIT;

-- 확인
SELECT AUTH_ID, AUTH_NM FROM T_AUTH ORDER BY AUTH_ID;
SELECT CODE_ID, DTL_CODE_ID, DTL_CODE_NM FROM T_CODE_DTL WHERE CODE_ID = 'PRJ_AUTH' ORDER BY SORT_ORD;
