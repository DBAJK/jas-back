-- ============================================================
-- 14_common_code.sql : 화면 선택지 · 상태 배지를 공통코드(시스템관리 > 코드관리)로
--   화면은 로그인 때 받은 공통코드로 선택지 이름과 순서를 그린다. 코드가 없으면 화면의 기본값을 쓴다
--
--   [자유 목록] 코드관리에서 하위코드를 추가 · 삭제하면 선택지도 바뀐다
--     PROJECT_STATUS (이미 있음) 프로젝트 상태
--     WORD_SE        표준단어 형태
--
--   [고정 값] 서버 로직이 값에 따라 갈리므로 하위코드 ID 는 바꾸지 않는다. 코드관리에서는 이름 · 정렬만 바꾼다
--     (하위코드를 지우거나 새 ID 를 넣어도 화면 선택지 값은 그대로다)
--     C001           사용여부 (이미 있음)
--     PRJ_AUTH       프로젝트 권한
--     STD_STTS       표준사전 상태
--     STD_CHG_TY     표준 변경 유형
--     STD_PRCS_STTS  표준 신청 처리 결과
--     SCAN_STTS      시큐어코딩 점검 상태
--
--   이미 있는 코드 · 하위코드는 건너뛴다 (코드관리에서 고친 이름을 덮어쓰지 않는다. 여러 번 실행해도 된다)
--   상태 : 미적용 (적용 후 다시 로그인하면 화면에 반영된다)
-- ============================================================

BEGIN;

INSERT INTO T_CODE (CODE_ID, CODE_NM, CODE_DC, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID) VALUES
    ('WORD_SE',       '표준단어 형태',        '표준단어 등록 · 수정의 형태 선택지 (자유 목록)',            NOW(), 'jgkim', NOW(), 'jgkim'),
    ('PRJ_AUTH',      '프로젝트 권한',        '프로젝트 접근 가능 사용자의 권한 (고정 값 : 이름 · 정렬만 변경)', NOW(), 'jgkim', NOW(), 'jgkim'),
    ('STD_STTS',      '표준사전 상태',        '표준단어 · 용어 상태 (고정 값 : 이름 · 정렬만 변경)',       NOW(), 'jgkim', NOW(), 'jgkim'),
    ('STD_CHG_TY',    '표준 변경 유형',       '변경 이력의 변경 유형 (고정 값 : 이름 · 정렬만 변경)',       NOW(), 'jgkim', NOW(), 'jgkim'),
    ('STD_PRCS_STTS', '표준 신청 처리 결과',  '표준 신청 · 신청 항목의 처리 결과 (고정 값 : 이름 · 정렬만 변경)', NOW(), 'jgkim', NOW(), 'jgkim'),
    ('SCAN_STTS',     '시큐어코딩 점검 상태', '시큐어코딩 점검 진행 상태 (고정 값 : 이름 · 정렬만 변경)',   NOW(), 'jgkim', NOW(), 'jgkim')
ON CONFLICT (CODE_ID) DO NOTHING;

INSERT INTO T_CODE_DTL (CODE_ID, DTL_CODE_ID, DTL_CODE_NM, DTL_CODE_DC, SORT_ORD, USE_YN, CREATR_ID, MDFR_ID) VALUES
    -- 표준단어 형태
    ('WORD_SE', '명사',   '명사',   NULL, 1, 'Y', 'jgkim', 'jgkim'),
    ('WORD_SE', '접두사', '접두사', NULL, 2, 'Y', 'jgkim', 'jgkim'),
    ('WORD_SE', '접미사', '접미사', NULL, 3, 'Y', 'jgkim', 'jgkim'),
    ('WORD_SE', '수식어', '수식어', NULL, 4, 'Y', 'jgkim', 'jgkim'),
    -- 프로젝트 권한
    ('PRJ_AUTH', 'MNGR', '표준관리자', '표준 신청 승인 · 반려, 표준사전 바로 수정 · 가져오기', 1, 'Y', 'jgkim', 'jgkim'),
    ('PRJ_AUTH', 'USER', '사용자',     '조회 · 채팅 신청',                                   2, 'Y', 'jgkim', 'jgkim'),
    -- 표준사전 상태
    ('STD_STTS', 'USE',        '사용',     NULL,                          1, 'Y', 'jgkim', 'jgkim'),
    ('STD_STTS', 'PENDING',    '승인대기', NULL,                          2, 'Y', 'jgkim', 'jgkim'),
    ('STD_STTS', 'VERIFY',     '검증필요', NULL,                          3, 'Y', 'jgkim', 'jgkim'),
    ('STD_STTS', 'DEPRECATED', '폐기예정', '대체 단어가 생겼거나 더 쓰지 않는 표준', 4, 'Y', 'jgkim', 'jgkim'),
    -- 표준 변경 유형
    ('STD_CHG_TY', 'NEW',    '신규',      NULL,                          1, 'Y', 'jgkim', 'jgkim'),
    ('STD_CHG_TY', 'RENAME', '명칭 변경', NULL,                          2, 'Y', 'jgkim', 'jgkim'),
    ('STD_CHG_TY', 'ATTR',   '속성 변경', NULL,                          3, 'Y', 'jgkim', 'jgkim'),
    ('STD_CHG_TY', 'MERGE',  '통합',      '폐기예정 + 대체 단어 지정',   4, 'Y', 'jgkim', 'jgkim'),
    ('STD_CHG_TY', 'DISUSE', '폐기',      '삭제',                        5, 'Y', 'jgkim', 'jgkim'),
    -- 표준 신청 처리 결과
    ('STD_PRCS_STTS', 'APPROVED', '승인',        NULL, 1, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'PARTIAL',  '부분승인',    NULL, 2, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'REJECTED', '반려',        NULL, 3, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'REUSE',    '기존 재사용', NULL, 4, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'WAIT',     '대기',        NULL, 5, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'DRAFT',    '초안',        NULL, 6, 'Y', 'jgkim', 'jgkim'),
    ('STD_PRCS_STTS', 'CANCEL',   '취소',        NULL, 7, 'Y', 'jgkim', 'jgkim'),
    -- 시큐어코딩 점검 상태
    ('SCAN_STTS', 'WAIT',    '대기',   NULL, 1, 'Y', 'jgkim', 'jgkim'),
    ('SCAN_STTS', 'RUNNING', '진행중', NULL, 2, 'Y', 'jgkim', 'jgkim'),
    ('SCAN_STTS', 'DONE',    '완료',   NULL, 3, 'Y', 'jgkim', 'jgkim'),
    ('SCAN_STTS', 'FAIL',    '실패',   NULL, 4, 'Y', 'jgkim', 'jgkim')
ON CONFLICT (CODE_ID, DTL_CODE_ID) DO NOTHING;

-- 테스트용 코드 T001 은 쓰는 곳이 없다. 지우려면 (하위코드가 있으면 먼저)
-- DELETE FROM T_CODE_DTL WHERE CODE_ID = 'T001';
-- DELETE FROM T_CODE     WHERE CODE_ID = 'T001';

COMMIT;

-- 확인
SELECT CODE_ID, DTL_CODE_ID, DTL_CODE_NM, SORT_ORD, USE_YN
FROM T_CODE_DTL
WHERE CODE_ID IN ('C001', 'PROJECT_STATUS', 'WORD_SE', 'PRJ_AUTH', 'STD_STTS', 'STD_CHG_TY', 'STD_PRCS_STTS', 'SCAN_STTS')
ORDER BY CODE_ID, SORT_ORD;
