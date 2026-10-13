-- ─────────────────────────────────────────────────────────
-- T_MENU 보완 (메뉴관리 화면)
-- ─────────────────────────────────────────────────────────

-- 1. 메뉴 ID 채번용 시퀀스
CREATE SEQUENCE IF NOT EXISTS SEQ_MENU;
SELECT SETVAL('SEQ_MENU', (SELECT COALESCE(MAX(MENU_ID::INT), 1) FROM T_MENU));

-- 2. 사용여부 (N 이면 라우트·사이드바 모두 제외, LEFT_MENU_YN 은 좌측 노출 여부)
ALTER TABLE T_MENU ADD COLUMN IF NOT EXISTS USE_YN CHAR(1) NOT NULL DEFAULT 'Y';
ALTER TABLE T_MENU ADD CONSTRAINT CK_MENU_USE_YN CHECK (USE_YN IN ('Y', 'N'));

-- 3. 필수값 / 기본값
UPDATE T_MENU SET ICON = NULL WHERE ICON = '';
ALTER TABLE T_MENU
    ALTER COLUMN MENU_NM SET NOT NULL,
    ALTER COLUMN MENU_ORD SET NOT NULL,
    ALTER COLUMN MENU_ORD SET DEFAULT 1,
    ALTER COLUMN LEFT_MENU_YN SET NOT NULL,
    ALTER COLUMN LEFT_MENU_YN SET DEFAULT 'Y',
    ADD CONSTRAINT CK_MENU_LEFT_MENU_YN CHECK (LEFT_MENU_YN IN ('Y', 'N'));

-- 4. 화면 경로 중복 방지 (라우트 path = 화면 파일 경로)
CREATE UNIQUE INDEX IF NOT EXISTS UX_MENU_URL ON T_MENU (MENU_URL) WHERE MENU_URL IS NOT NULL;
CREATE INDEX IF NOT EXISTS IX_MENU_UPPER ON T_MENU (UPPER_MENU_ID, MENU_ORD);

-- 5. 파생 컬럼 제거 (깊이는 재귀 CTE 로 계산)
ALTER TABLE T_MENU DROP COLUMN IF EXISTS MENU_DPT;

-- 6. 데이터 정정 : 참고 게시판 상세/생성의 상위 메뉴 홈(2) → 참고 게시판(1)
UPDATE T_MENU SET UPPER_MENU_ID = '1', MENU_ORD = 1 WHERE MENU_ID = '3';
UPDATE T_MENU SET UPPER_MENU_ID = '1', MENU_ORD = 2 WHERE MENU_ID = '8';


-- ─────────────────────────────────────────────────────────
-- 7. 루트 '0' → NULL + 자기참조 FK (적용 완료. 백엔드는 루트를 NULL 로 조회·저장)
--    이전 버전 백엔드(UserService.toTree)는 UPPER_MENU_ID 가 NULL 이면 NPE 로 로그인이 실패하므로 함께 업데이트 필요
-- ─────────────────────────────────────────────────────────
UPDATE T_MENU SET UPPER_MENU_ID = NULL WHERE UPPER_MENU_ID = '0';
ALTER TABLE T_MENU ADD CONSTRAINT FK_MENU_UPPER FOREIGN KEY (UPPER_MENU_ID) REFERENCES T_MENU (MENU_ID);
