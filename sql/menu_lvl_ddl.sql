-- ─────────────────────────────────────────────────────────
-- T_MENU 메뉴 깊이(MENU_LVL) 추가 + 트리 순서 조회 뷰
--   메뉴는 2depth 까지만 사용 : 1depth(UPPER_MENU_ID NULL) → 2depth(UPPER_MENU_ID = 1depth 메뉴 ID)
--   MENU_ORD 는 같은 상위 메뉴 안에서의 순서. 전체 트리 순서로 보려면 V_MENU_TREE 의 TREE_ORD 로 정렬
--   menu_ddl.sql 적용 이후 상태 기준
-- ─────────────────────────────────────────────────────────
BEGIN;

-- 1. 메뉴 깊이
ALTER TABLE T_MENU ADD COLUMN MENU_LVL INTEGER;
UPDATE T_MENU SET MENU_LVL = CASE WHEN UPPER_MENU_ID IS NULL THEN 1 ELSE 2 END;
ALTER TABLE T_MENU
    ALTER COLUMN MENU_LVL SET NOT NULL,
    ADD CONSTRAINT CK_MENU_LVL CHECK (
        (MENU_LVL = 1 AND UPPER_MENU_ID IS NULL)
        OR (MENU_LVL = 2 AND UPPER_MENU_ID IS NOT NULL)
    );

COMMENT ON COLUMN T_MENU.MENU_LVL      IS '메뉴 깊이 (1: 1depth, 2: 2depth)';
COMMENT ON COLUMN T_MENU.UPPER_MENU_ID IS '상위 메뉴 ID (1depth 는 NULL)';
COMMENT ON COLUMN T_MENU.MENU_ORD      IS '같은 상위 메뉴 안에서의 정렬순서';

-- 2. 트리 순서 조회 뷰 (SELECT * FROM V_MENU_TREE 로 사람이 보기 쉽게)
--    TREE_ORD : 1depth '04', 2depth '04-01' (상위 정렬-자기 정렬, 눈으로 보기용)
--    프로그램 정렬은 ROOT_ORD, ROOT_ID, MENU_LVL, MENU_ORD, MENU_ID 로 한다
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
ORDER BY
    COALESCE(P.MENU_ORD, M.MENU_ORD), COALESCE(P.MENU_ID, M.MENU_ID)::INTEGER, M.MENU_LVL, M.MENU_ORD, M.MENU_ID::INTEGER;

COMMENT ON VIEW V_MENU_TREE IS '메뉴 트리 순서 조회 (TREE_ORD: 1depth 04 / 2depth 04-01)';

COMMIT;

-- 확인
-- SELECT TREE_ORD, MENU_LVL, MENU_ID, MENU_NM, UPPER_MENU_NM, MENU_URL FROM V_MENU_TREE;
