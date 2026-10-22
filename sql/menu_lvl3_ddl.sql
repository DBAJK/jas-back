-- ─────────────────────────────────────────────────────────
-- 메뉴 3depth 허용
--   1depth(UPPER_MENU_ID NULL) → 2depth → 3depth
--   - CK_MENU_LVL : MENU_LVL 1~3
--   - MENU_LVL 을 실제 깊이로 정정 (코드관리 > 코드상세 처럼 3depth 로 들어가 있던 데이터)
--   - V_MENU_TREE : 3단계 트리 순서 (TREE_ORD 04 / 04-05 / 04-05-01)
--   "상위 메뉴 깊이 + 1 = 자기 깊이" 는 CHECK 로 표현할 수 없어 서버(MenuService)에서 맞춘다
--
-- ※ 실행 순서 : menu_lvl_ddl.sql → menu_auth_ddl.sql → menu_del_ddl.sql → 이 파일
-- ※ menu_fix_code_detail.sql(코드상세를 2depth 로 옮기는 정정)은 3depth 를 허용하므로 실행하지 않는다
-- ─────────────────────────────────────────────────────────
BEGIN;

-- 1. 깊이 제약 1~3
ALTER TABLE T_MENU DROP CONSTRAINT IF EXISTS CK_MENU_LVL;

-- 2. MENU_LVL 을 실제 깊이로 정정
WITH RECURSIVE D AS (
    SELECT MENU_ID, 1 AS LVL FROM T_MENU WHERE UPPER_MENU_ID IS NULL
    UNION ALL
    SELECT C.MENU_ID, D.LVL + 1 FROM T_MENU C JOIN D ON C.UPPER_MENU_ID = D.MENU_ID WHERE D.LVL < 10
)
UPDATE T_MENU T
SET MENU_LVL = D.LVL
FROM D
WHERE T.MENU_ID = D.MENU_ID
  AND T.MENU_LVL != D.LVL;

ALTER TABLE T_MENU ADD CONSTRAINT CK_MENU_LVL CHECK (
    (MENU_LVL = 1 AND UPPER_MENU_ID IS NULL)
    OR (MENU_LVL IN (2, 3) AND UPPER_MENU_ID IS NOT NULL)
);
COMMENT ON COLUMN T_MENU.MENU_LVL IS '메뉴 깊이 (1: 1depth, 2: 2depth, 3: 3depth)';

-- 3. 트리 순서 조회 뷰 (3단계, 삭제 메뉴 제외)
--    TREE_ORD : 1depth '04', 2depth '04-05', 3depth '04-05-01' (눈으로 보기용)
--    프로그램 정렬은 ROOT_ORD, ROOT_ID, MID_ORD, MID_ID, MENU_LVL, MENU_ORD, MENU_ID 로 한다
--      ROOT_* : 소속 1depth, MID_* : 소속 2depth (1depth 행은 0)
--    UPPER_USE_YN : 상위 메뉴(부모 · 조부모)가 모두 사용 중이면 Y
--    컬럼 순서가 바뀌므로 DROP 후 생성
DROP VIEW IF EXISTS V_MENU_TREE;
CREATE VIEW V_MENU_TREE AS
SELECT
    LPAD(COALESCE(G.MENU_ORD, P.MENU_ORD, M.MENU_ORD)::TEXT, 2, '0')
        || CASE WHEN M.MENU_LVL >= 2 THEN '-' || LPAD(COALESCE(CASE WHEN M.MENU_LVL = 3 THEN P.MENU_ORD END, M.MENU_ORD)::TEXT, 2, '0') ELSE '' END
        || CASE WHEN M.MENU_LVL = 3 THEN '-' || LPAD(M.MENU_ORD::TEXT, 2, '0') ELSE '' END AS TREE_ORD
    , M.MENU_LVL
    , COALESCE(G.MENU_ORD, P.MENU_ORD, M.MENU_ORD)  AS ROOT_ORD
    , COALESCE(G.MENU_ID, P.MENU_ID, M.MENU_ID)     AS ROOT_ID
    , CASE M.MENU_LVL WHEN 1 THEN 0 WHEN 2 THEN M.MENU_ORD ELSE P.MENU_ORD END              AS MID_ORD
    , CASE M.MENU_LVL WHEN 1 THEN '0' WHEN 2 THEN M.MENU_ID ELSE P.MENU_ID END             AS MID_ID
    , M.MENU_ID
    , M.UPPER_MENU_ID
    , P.MENU_NM                 AS UPPER_MENU_NM
    , M.MENU_NM
    , M.MENU_URL
    , M.MENU_ORD
    , M.ICON
    , M.LEFT_MENU_YN
    , M.USE_YN
    , CASE WHEN COALESCE(P.USE_YN, 'Y') = 'Y' AND COALESCE(G.USE_YN, 'Y') = 'Y' THEN 'Y' ELSE 'N' END AS UPPER_USE_YN
FROM
    T_MENU M
    LEFT JOIN T_MENU P ON P.MENU_ID = M.UPPER_MENU_ID
    LEFT JOIN T_MENU G ON G.MENU_ID = P.UPPER_MENU_ID
WHERE
    M.DEL_YN = 'N'
ORDER BY
    COALESCE(G.MENU_ORD, P.MENU_ORD, M.MENU_ORD)
    , COALESCE(G.MENU_ID, P.MENU_ID, M.MENU_ID)::INTEGER
    , CASE M.MENU_LVL WHEN 1 THEN 0 WHEN 2 THEN M.MENU_ORD ELSE P.MENU_ORD END
    , (CASE M.MENU_LVL WHEN 1 THEN '0' WHEN 2 THEN M.MENU_ID ELSE P.MENU_ID END)::INTEGER
    , M.MENU_LVL, M.MENU_ORD, M.MENU_ID::INTEGER;

COMMENT ON VIEW V_MENU_TREE IS '메뉴 트리 순서 조회(3depth), 삭제(DEL_YN=Y) 메뉴 제외 (TREE_ORD: 04 / 04-05 / 04-05-01)';

COMMIT;

-- 확인
-- SELECT TREE_ORD, MENU_LVL, MENU_ID, MENU_NM, UPPER_MENU_NM, MENU_URL FROM V_MENU_TREE;
