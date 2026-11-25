-- ============================================================
-- 19_dbadmin_menu.sql : DB관리자(시스템 권한 dbadmin) 메뉴 권한
--   DB관리자는 프로젝트에 속하지 않아도 모든 프로젝트의 표준사전을 보고 고친다 (서버 : ProjectDao.isDbAdmin, ChatAccessChecker.canEditStd)
--   승인 · 반려는 그 프로젝트의 표준관리자(프로젝트 권한 MNGR)만. 채팅은 프로젝트 구성원만이라 채팅 메뉴는 주지 않는다
--   메뉴 : 대시보드, 데이터표준 > 표준사전(단어 · 용어 · 가져오기 · 유사어 검증) · 공통표준 조회 · 변경 이력(조회 · 상세 · 처리 이력)
--   상태 : 미적용 (백엔드 재시작 불필요, 적용 후 dbadmin 사용자는 다시 로그인)
-- ============================================================

BEGIN;

INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT 'dbadmin', M.MENU_ID, V.C_YN, 'Y', V.U_YN, V.D_YN, CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'
FROM T_MENU M
    JOIN (VALUES
        ('/main/Home',          'Y', 'Y', 'Y'),
        ('/std/WordManage',     'Y', 'Y', 'Y'),
        ('/std/TermManage',     'Y', 'Y', 'Y'),
        ('/std/StdImport',      'Y', 'Y', 'Y'),
        ('/std/SimilarVerify',  'Y', 'Y', 'Y'),
        ('/std/CmnStd',         'N', 'N', 'N'),
        ('/hist/ChgHist',       'N', 'N', 'N'),
        ('/hist/ChgHistDetail', 'N', 'N', 'N'),
        ('/hist/PrcsHist',      'N', 'N', 'N')
    ) AS V (MENU_URL, C_YN, U_YN, D_YN) ON V.MENU_URL = M.MENU_URL
ON CONFLICT (AUTH_ID, MENU_ID) DO UPDATE SET C_YN = EXCLUDED.C_YN, R_YN = 'Y', U_YN = EXCLUDED.U_YN, D_YN = EXCLUDED.D_YN, MDFCN_DT = CURRENT_DATE, MDFR_ID = 'jgkim';

-- 상위 메뉴(데이터표준 · 표준사전 · 공통표준 · 변경 이력)는 조회만
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT DISTINCT 'dbadmin', P.MENU_ID, 'N', 'Y', 'N', 'N', CURRENT_DATE, 'jgkim', CURRENT_DATE, 'jgkim'
FROM T_MENU_AUTH A
    JOIN T_MENU C ON C.MENU_ID = A.MENU_ID
    JOIN T_MENU P ON P.MENU_ID IN (C.UPPER_MENU_ID, (SELECT G.UPPER_MENU_ID FROM T_MENU G WHERE G.MENU_ID = C.UPPER_MENU_ID))
WHERE A.AUTH_ID = 'dbadmin'
    AND P.MENU_URL IS NULL
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;

-- 확인
SELECT M.MENU_ID, M.MENU_NM, M.MENU_URL, A.C_YN || A.R_YN || A.U_YN || A.D_YN AS CRUD
FROM T_MENU_AUTH A JOIN T_MENU M ON M.MENU_ID = A.MENU_ID
WHERE A.AUTH_ID = 'dbadmin'
ORDER BY M.MENU_ID::INTEGER;
