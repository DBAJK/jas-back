-- ═════════════════════════════════════════════════════════
-- 04. 표준 변경 이력 (변경 이력 조회 · 변경 상세 · 처리 이력)
--   테이블은 새로 만들지 않는다. 확정 영역(T_JS_STD_*) 의 차수 행과 채팅 신청(T_STD_REQ · T_STD_REQ_ITEM) 을 조회만 한다
--   사전 조건 : 01_std.sql 의 [12] (T_JS_STD_*), 02_chat.sql (T_STD_REQ)
--   상태 : 미적용 (2026-10-28 작성). 여러 번 실행해도 되도록 NOT EXISTS · ON CONFLICT 사용
-- ═════════════════════════════════════════════════════════

-- ─────────────────────────────────────────────────────────
-- [1] 메뉴 등록 : 표준 변경 이력 > 변경 이력 조회 · 변경 상세 · 처리 이력 (admin 조회 권한)
--   표준사전 관리(3) 바로 다음(4) 에 넣고, 4 번 이후 최상위 메뉴는 한 칸씩 민다
-- ─────────────────────────────────────────────────────────
BEGIN;

UPDATE T_MENU
SET MENU_ORD = MENU_ORD + 1, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE UPPER_MENU_ID IS NULL
    AND MENU_ORD >= 4
    AND NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_NM = '표준 변경 이력' AND UPPER_MENU_ID IS NULL);

WITH P AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 1, NULL, '표준 변경 이력', NULL, 4, 'calendar', 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
    WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_NM = '표준 변경 이력' AND UPPER_MENU_ID IS NULL)
    RETURNING MENU_ID
), M AS (
    INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
    SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, P.MENU_ID, C.MENU_NM, C.MENU_URL, C.MENU_ORD, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
    FROM P
    CROSS JOIN (VALUES
        ('변경 이력 조회', '/hist/ChgHist', 1)
        , ('변경 상세', '/hist/ChgHistDetail', 2)
        , ('처리 이력', '/hist/PrcsHist', 3)
    ) AS C (MENU_NM, MENU_URL, MENU_ORD)
    RETURNING MENU_ID
)
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT 'admin', X.MENU_ID, 'N', 'Y', 'N', 'N', 'jgkim', 'jgkim'
FROM (SELECT MENU_ID FROM P UNION ALL SELECT MENU_ID FROM M) X
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;

-- 확인
-- SELECT MENU_ID, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD FROM T_MENU WHERE MENU_URL LIKE '/hist/%' OR MENU_NM = '표준 변경 이력';
