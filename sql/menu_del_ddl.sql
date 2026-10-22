-- ─────────────────────────────────────────────────────────
-- T_MENU 소프트 삭제
--   메뉴 삭제 시 행을 지우지 않고 DEL_YN = 'Y' 로 표시한다.
--   (이전 : DELETE → FK_MENU_AUTH_MENU ON DELETE CASCADE 로 그 메뉴의 권한 설정(T_MENU_AUTH)까지 함께 사라짐)
--   - 삭제된 메뉴는 V_MENU_TREE 에서 빠지므로 사이드바 · 메뉴관리 · 메뉴권한관리 화면에 나오지 않는다
--   - 메뉴 경로 중복 검사(UX_MENU_URL)는 삭제되지 않은 메뉴끼리만 → 삭제한 메뉴의 경로를 새 메뉴가 다시 쓸 수 있다
--   - USE_YN(사용 여부)은 그대로 '잠시 끄기' 용도, DEL_YN 은 '삭제'
--   menu_lvl_ddl.sql, menu_auth_ddl.sql 적용 이후 상태 기준
-- ─────────────────────────────────────────────────────────
BEGIN;

-- 1. 삭제 여부 · 삭제 일시 · 삭제자
ALTER TABLE T_MENU
    ADD COLUMN IF NOT EXISTS DEL_YN  CHAR(1)     NOT NULL DEFAULT 'N',
    ADD COLUMN IF NOT EXISTS DEL_DT  TIMESTAMP,
    ADD COLUMN IF NOT EXISTS DELR_ID VARCHAR(50);
ALTER TABLE T_MENU DROP CONSTRAINT IF EXISTS CK_MENU_DEL_YN;
ALTER TABLE T_MENU ADD CONSTRAINT CK_MENU_DEL_YN CHECK (DEL_YN IN ('Y', 'N'));

COMMENT ON COLUMN T_MENU.DEL_YN  IS '삭제 여부 (Y 면 모든 화면 · 조회에서 제외, 행과 메뉴 권한은 보관)';
COMMENT ON COLUMN T_MENU.DEL_DT  IS '삭제 일시';
COMMENT ON COLUMN T_MENU.DELR_ID IS '삭제자 ID';

-- 2. 경로 중복 방지는 삭제되지 않은 메뉴끼리만
DROP INDEX IF EXISTS UX_MENU_URL;
CREATE UNIQUE INDEX UX_MENU_URL ON T_MENU (MENU_URL) WHERE MENU_URL IS NOT NULL AND DEL_YN = 'N';

-- 3. 트리 조회 뷰 : 삭제된 메뉴 제외 (컬럼 구성은 menu_lvl_ddl.sql 과 같음)
CREATE OR REPLACE VIEW V_MENU_TREE AS
SELECT
    LPAD(COALESCE(P.MENU_ORD, M.MENU_ORD)::TEXT, 2, '0')
        || CASE WHEN M.MENU_LVL = 2 THEN '-' || LPAD(M.MENU_ORD::TEXT, 2, '0') ELSE '' END AS TREE_ORD
    , M.MENU_LVL
    , COALESCE(P.MENU_ORD, M.MENU_ORD)  AS ROOT_ORD    -- 소속 1depth 정렬순서 (정렬용)
    , COALESCE(P.MENU_ID, M.MENU_ID)    AS ROOT_ID     -- 소속 1depth 메뉴 ID (정렬용)
    , M.MENU_ID
    , M.UPPER_MENU_ID
    , P.MENU_NM                 AS UPPER_MENU_NM
    , M.MENU_NM
    , M.MENU_URL
    , M.MENU_ORD
    , M.ICON
    , M.LEFT_MENU_YN
    , M.USE_YN
    , COALESCE(P.USE_YN, 'Y')   AS UPPER_USE_YN
FROM
    T_MENU M
    LEFT JOIN T_MENU P ON P.MENU_ID = M.UPPER_MENU_ID
WHERE
    M.DEL_YN = 'N'
ORDER BY
    COALESCE(P.MENU_ORD, M.MENU_ORD), COALESCE(P.MENU_ID, M.MENU_ID)::INTEGER, M.MENU_LVL, M.MENU_ORD, M.MENU_ID::INTEGER;

COMMENT ON VIEW V_MENU_TREE IS '메뉴 트리 순서 조회, 삭제(DEL_YN=Y) 메뉴 제외 (TREE_ORD: 1depth 04 / 2depth 04-01)';

COMMIT;

-- 확인
-- SELECT MENU_ID, MENU_NM, MENU_URL, DEL_YN, DEL_DT, DELR_ID FROM T_MENU ORDER BY MENU_ID::INTEGER;
-- 삭제한 메뉴 되살리기 (경로가 다른 메뉴와 겹치면 UX_MENU_URL 위반)
-- UPDATE T_MENU SET DEL_YN = 'N', DEL_DT = NULL, DELR_ID = NULL WHERE MENU_ID = '?';
