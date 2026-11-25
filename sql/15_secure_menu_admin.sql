-- ============================================================
-- 15_secure_menu_admin.sql : 소스 보안 메뉴 중 시큐어코딩 점검만 모든 사용자, 나머지는 관리자만
--   - 시큐어코딩 점검(/secure/SecureCoding)   : 그대로 (관리자 · 사용자)
--   - 점검 결과 조회(/secure/ScanResult)      : 관리자만
--   - 오탐 관리(/secure/FpManage)             : 관리자만
--   - 룰 · 항목 정의 조회(/secure/RuleManage) : 관리자만
--   메뉴 권한(T_MENU_AUTH)에서 admin 이 아닌 권한의 행을 지운다. 메뉴권한관리 화면에서 다시 줄 수 있다
--   API 도 같은 메뉴 권한을 본다 (SecureController). 오탐 처리 · 해제는 오탐 관리 수정(U) 권한이 있어야 한다
--   상태 : 미적용 (적용 후 다시 로그인하면 메뉴에 반영된다)
-- ============================================================

BEGIN;

DELETE FROM T_MENU_AUTH A
USING T_MENU M
WHERE M.MENU_ID = A.MENU_ID
    AND M.MENU_URL IN ('/secure/ScanResult', '/secure/FpManage', '/secure/RuleManage')
    AND A.AUTH_ID <> 'admin';

COMMIT;

-- 확인
SELECT M.MENU_NM, M.MENU_URL, A.AUTH_ID, A.C_YN, A.R_YN, A.U_YN, A.D_YN
FROM T_MENU M
    LEFT JOIN T_MENU_AUTH A ON A.MENU_ID = M.MENU_ID
WHERE M.MENU_URL LIKE '/secure/%'
ORDER BY M.MENU_ORD, A.AUTH_ID;
