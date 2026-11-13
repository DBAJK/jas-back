-- ═════════════════════════════════════════════════════════
-- 08. 메뉴 재배치 : 업무 영역(데이터표준 · 소스 보안)으로 묶기 (2026-11-10)
--   왼쪽 메뉴는 1단계 · 화면 없는 메뉴를 영역 제목으로 그린다 (jas-front components/main/SideBar.jsx)
--
--   대시보드                         /main/Home              (홈 이름 변경)
--   데이터표준                       (새 영역)
--     채팅                           /chat/ChatRoom
--     표준사전                       (표준사전 관리 이름 변경)
--       표준단어 관리 · 표준용어 관리 · 유사어 검증 · 표준사전 가져오기
--     공통표준                       (새 묶음)
--       공통표준 조회                /std/CmnStd             (새 화면)
--     변경 이력                      (표준 변경 이력 이름 변경)
--       변경 이력 조회 · 처리 이력   (변경 상세는 메뉴에서 숨김, 목록에서 들어간다)
--   소스 보안                        (새 영역)
--     시큐어코딩 점검                /secure/SecureCoding    (시큐어코딩 이름 변경)
--     점검 결과 조회                 /secure/ScanResult      (새 화면)
--     오탐 관리                      /secure/FpManage        (새 화면)
--     룰 · 항목 정의 조회            /secure/RuleManage      (새 화면)
--   ERD 에디터 · 참고 게시판 · 시스템관리(프로젝트 관리 포함) : 그대로 (순서만 뒤로)
--
--   권한 : 새 화면은 비슷한 기존 화면의 권한을 그대로 복사한다
--          (공통표준 조회 ← 표준단어 관리, 점검 결과 · 오탐 · 룰 ← 시큐어코딩)
--          영역 · 묶음 메뉴는 하위에 볼 수 있는 화면이 있으면 자동으로 보이므로 권한을 주지 않는다
--   이 스크립트는 공유 DB 의 메뉴 ID (2 · 10 · 22 · 27 · 28 ...) 기준이다
--   상태 : 적용 (2026-11-10). 프로젝트 관리 순서 정정은 아래 2. 의 19 · 20 두 줄만 다시 실행. 영역 · 화면 추가는 NOT EXISTS 로 막아 두어 다시 실행해도 겹치지 않는다
-- ═════════════════════════════════════════════════════════
BEGIN;

-- ───── 1. 영역 메뉴 (1단계, 화면 없음) ─────
INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 1, NULL, '데이터표준', NULL, 2, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_NM = '데이터표준' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N');

INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 1, NULL, '소스 보안', NULL, 3, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
WHERE NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_NM = '소스 보안' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N');

-- ───── 2. 1단계 순서 · 이름 ─────
UPDATE T_MENU SET MENU_NM = '대시보드', MENU_ORD = 1, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '2';
-- 프로젝트 관리(19)는 시스템관리 아래로 옮겨져 있다 (2026-11-10 메뉴관리). 사용자관리(5) 다음, 프로젝트 상세(숨김)는 그 뒤
UPDATE T_MENU SET MENU_ORD = 6, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '19';   -- 프로젝트 관리
UPDATE T_MENU SET MENU_ORD = 7, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '20';   -- 프로젝트 상세
UPDATE T_MENU SET MENU_ORD = 5, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '21';   -- ERD 에디터
UPDATE T_MENU SET MENU_ORD = 6, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '1';    -- 참고 게시판
UPDATE T_MENU SET MENU_ORD = 7, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '4';    -- 시스템관리

-- ───── 3. 데이터표준 아래 ─────
-- 채팅
UPDATE T_MENU
SET UPPER_MENU_ID = (SELECT MENU_ID FROM T_MENU WHERE MENU_NM = '데이터표준' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N')
    , MENU_LVL = 2, MENU_ORD = 1, ICON = NULL, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_ID = '10';

-- 표준사전 (하위 4개는 3단계로)
UPDATE T_MENU
SET UPPER_MENU_ID = (SELECT MENU_ID FROM T_MENU WHERE MENU_NM = '데이터표준' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N')
    , MENU_NM = '표준사전', MENU_LVL = 2, MENU_ORD = 2, ICON = NULL, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_ID = '22';
UPDATE T_MENU SET MENU_LVL = 3, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE UPPER_MENU_ID = '22';

-- 공통표준 > 공통표준 조회
INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, D.MENU_ID, '공통표준', NULL, 3, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
FROM T_MENU D
WHERE D.MENU_NM = '데이터표준' AND D.UPPER_MENU_ID IS NULL AND D.DEL_YN = 'N'
    AND NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_NM = '공통표준' AND UPPER_MENU_ID = D.MENU_ID AND DEL_YN = 'N');

INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 3, C.MENU_ID, '공통표준 조회', '/std/CmnStd', 1, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
FROM T_MENU C
    JOIN T_MENU D ON D.MENU_ID = C.UPPER_MENU_ID AND D.MENU_NM = '데이터표준' AND D.UPPER_MENU_ID IS NULL
WHERE C.MENU_NM = '공통표준' AND C.DEL_YN = 'N'
    AND NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = '/std/CmnStd' AND DEL_YN = 'N');

-- 변경 이력 (하위 3개는 3단계로, 변경 상세는 메뉴에서 숨김)
UPDATE T_MENU
SET UPPER_MENU_ID = (SELECT MENU_ID FROM T_MENU WHERE MENU_NM = '데이터표준' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N')
    , MENU_NM = '변경 이력', MENU_LVL = 2, MENU_ORD = 4, ICON = NULL, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_ID = '28';
UPDATE T_MENU SET MENU_LVL = 3, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE UPPER_MENU_ID = '28';
UPDATE T_MENU SET LEFT_MENU_YN = 'N', MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '30';      -- 변경 상세
UPDATE T_MENU SET MENU_ORD = 2, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '31';            -- 처리 이력
UPDATE T_MENU SET MENU_ORD = 3, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim' WHERE MENU_ID = '30';

-- ───── 4. 소스 보안 아래 ─────
UPDATE T_MENU
SET UPPER_MENU_ID = (SELECT MENU_ID FROM T_MENU WHERE MENU_NM = '소스 보안' AND UPPER_MENU_ID IS NULL AND DEL_YN = 'N')
    , MENU_NM = '시큐어코딩 점검', MENU_LVL = 2, MENU_ORD = 1, ICON = NULL, MDFCN_DT = CURRENT_TIMESTAMP, MDFR_ID = 'jgkim'
WHERE MENU_ID = '27';

INSERT INTO T_MENU (MENU_ID, MENU_LVL, UPPER_MENU_ID, MENU_NM, MENU_URL, MENU_ORD, ICON, LEFT_MENU_YN, USE_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
SELECT NEXTVAL('SEQ_MENU')::VARCHAR, 2, S.MENU_ID, X.MENU_NM, X.MENU_URL, X.MENU_ORD, NULL, 'Y', 'Y', CURRENT_TIMESTAMP, 'jgkim', CURRENT_TIMESTAMP, 'jgkim'
FROM T_MENU S
    CROSS JOIN (VALUES
        ('점검 결과 조회', '/secure/ScanResult', 2),
        ('오탐 관리', '/secure/FpManage', 3),
        ('룰 · 항목 정의 조회', '/secure/RuleManage', 4)
    ) AS X (MENU_NM, MENU_URL, MENU_ORD)
WHERE S.MENU_NM = '소스 보안' AND S.UPPER_MENU_ID IS NULL AND S.DEL_YN = 'N'
    AND NOT EXISTS (SELECT 1 FROM T_MENU WHERE MENU_URL = X.MENU_URL AND DEL_YN = 'N');

-- ───── 5. 새 화면 권한 : 비슷한 기존 화면 권한 복사 ─────
INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT A.AUTH_ID, M.MENU_ID, A.C_YN, A.R_YN, A.U_YN, A.D_YN, 'jgkim', 'jgkim'
FROM T_MENU_AUTH A
    JOIN T_MENU M ON M.MENU_URL = '/std/CmnStd' AND M.DEL_YN = 'N'
WHERE A.MENU_ID = '23'                  -- 표준단어 관리
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

INSERT INTO T_MENU_AUTH (AUTH_ID, MENU_ID, C_YN, R_YN, U_YN, D_YN, CREATR_ID, MDFR_ID)
SELECT A.AUTH_ID, M.MENU_ID, A.C_YN, A.R_YN, A.U_YN, A.D_YN, 'jgkim', 'jgkim'
FROM T_MENU_AUTH A
    JOIN T_MENU M ON M.MENU_URL IN ('/secure/ScanResult', '/secure/FpManage', '/secure/RuleManage') AND M.DEL_YN = 'N'
WHERE A.MENU_ID = '27'                  -- 시큐어코딩 점검
ON CONFLICT (AUTH_ID, MENU_ID) DO NOTHING;

COMMIT;

-- 확인 : 메뉴 트리 (영역 → 묶음 → 화면 순)
-- SELECT TREE_ORD, MENU_LVL, MENU_ID, MENU_NM, MENU_URL, LEFT_MENU_YN FROM V_MENU_TREE ORDER BY TREE_ORD;
-- 확인 : 새 화면 권한
-- SELECT M.MENU_NM, A.AUTH_ID, A.R_YN FROM T_MENU_AUTH A JOIN T_MENU M ON M.MENU_ID = A.MENU_ID
-- WHERE M.MENU_URL IN ('/std/CmnStd', '/secure/ScanResult', '/secure/FpManage', '/secure/RuleManage');
