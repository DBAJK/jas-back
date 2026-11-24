-- ============================================================
-- 13_std_mngr_pk.sql : 표준관리자를 프로젝트 사용자 권한으로 옮기고 T_STD_MNGR 삭제
--   - 기존 T_STD_MNGR 는 PK 가 USER_ID 하나라 한 사용자가 한 프로젝트의 표준관리자만 될 수 있었고,
--     지정할 화면도 없었다
--   - 프로젝트 접근 가능 사용자(T_PROJECT_USER)에 프로젝트 권한(PRJ_AUTH_CD)을 두고
--     프로젝트 관리 > 프로젝트 상세에서 지정한다
--       MNGR : 표준관리자 (표준 신청 승인 · 반려, 승인 채널, 표준사전 바로 수정 · 가져오기)
--       USER : 사용자 (조회 · 채팅 신청)
--   - 기존 T_STD_MNGR 등록자(USE_YN = 'Y')는 그 프로젝트 구성원이면 MNGR 로 옮긴다
--   - 상태 : 미적용 (적용 후 백엔드 재시작)
-- ============================================================

BEGIN;

ALTER TABLE T_PROJECT_USER ADD COLUMN IF NOT EXISTS PRJ_AUTH_CD VARCHAR(10) NOT NULL DEFAULT 'USER';
ALTER TABLE T_PROJECT_USER DROP CONSTRAINT IF EXISTS CK_PROJECT_USER_AUTH;
ALTER TABLE T_PROJECT_USER ADD CONSTRAINT CK_PROJECT_USER_AUTH CHECK (PRJ_AUTH_CD IN ('MNGR', 'USER'));
COMMENT ON COLUMN T_PROJECT_USER.PRJ_AUTH_CD IS '프로젝트 권한 (MNGR 표준관리자 / USER 사용자)';

-- 기존 표준관리자 옮기기
UPDATE T_PROJECT_USER PU
SET PRJ_AUTH_CD = 'MNGR'
FROM T_STD_MNGR G
WHERE G.USE_YN = 'Y'
    AND G.PROJECT_ID = PU.PROJECT_ID
    AND G.USER_ID = PU.USER_ID;

-- JAS(Jamong Standard) 프로젝트 표준관리자
UPDATE T_PROJECT_USER SET PRJ_AUTH_CD = 'MNGR' WHERE PROJECT_ID = 25 AND USER_ID = 'jgkim';

DROP TABLE T_STD_MNGR;

COMMIT;

-- 확인
SELECT PROJECT_ID, USER_ID, PRJ_AUTH_CD FROM T_PROJECT_USER ORDER BY PROJECT_ID, USER_ID;
