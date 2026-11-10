-- ═════════════════════════════════════════════════════════
-- 09. 메뉴 아이콘 : 08 에서 만든 영역 메뉴에 아이콘 (2026-11-10)
--   왼쪽 메뉴는 1단계에만 아이콘을 둔다 (대시보드 home · ERD 에디터 erd · 참고 게시판 dashboard · 시스템관리 config 는 그대로)
--   새 아이콘 : std 📚 · shield 🛡️ (jas-front src/css/base.css, 메뉴관리 아이콘 선택지에도 추가)
--   상태 : 미적용 (2026-11-10 작성). 여러 번 실행해도 된다
-- ═════════════════════════════════════════════════════════
BEGIN;

UPDATE T_MENU SET ICON = 'std', MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_NM = '데이터표준' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N';

UPDATE T_MENU SET ICON = 'shield', MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_NM = '소스 보안' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N';

COMMIT;

-- 확인
-- SELECT MENU_ID, MENU_NM, ICON FROM T_MENU WHERE UPPER_MENU_ID IS NULL AND DEL_YN = 'N' ORDER BY MENU_ORD;
