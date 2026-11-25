-- ═════════════════════════════════════════════════════════
-- 07. 시큐어코딩 점검 실패 단계 (UID_SEC_001 실패 사유 팝업)
--   T_SEC_SCAN 에 실패 단계(FAIL_STEP) 컬럼을 더한다. 실패했을 때만 값이 있다
--     READY    점검 준비     : 상태 변경 · 오탐 목록 조회
--     RULE     룰 불러오기   : 사용 중인 룰 조회
--     UNZIP    압축 해제     : ZIP 열기 · 파일 읽기 (손상 · 형식 오류)
--     SCAN     룰 점검       : 파일별 룰 적용 (한도 초과 포함)
--     SAVE     결과 저장     : 탐지 · 건수 저장
--     RESTART  서버 재시작   : 점검 도중 서버가 다시 시작되어 중단
--   이 스크립트를 적용해야 새 백엔드의 점검 목록 조회가 동작한다 (컬럼 추가만이라 이전 백엔드에는 영향 없음)
--   상태 : 미적용 (2026-11-10 작성). 여러 번 실행해도 되도록 IF NOT EXISTS 사용
-- ═════════════════════════════════════════════════════════
BEGIN;

ALTER TABLE T_SEC_SCAN ADD COLUMN IF NOT EXISTS FAIL_STEP VARCHAR(10);

COMMENT ON COLUMN T_SEC_SCAN.FAIL_STEP IS '실패 단계 (READY 점검 준비, RULE 룰 불러오기, UNZIP 압축 해제, SCAN 룰 점검, SAVE 결과 저장, RESTART 서버 재시작)';

-- 이미 실패한 점검 : 메시지로 알 수 있는 것만 채운다 (나머지는 비워 두면 화면에 '-')
UPDATE T_SEC_SCAN SET FAIL_STEP = 'RESTART'
WHERE STTS_CD = 'FAIL' AND FAIL_STEP IS NULL AND FAIL_RSN LIKE '서버가 다시 시작되어%';

UPDATE T_SEC_SCAN SET FAIL_STEP = 'UNZIP'
WHERE STTS_CD = 'FAIL' AND FAIL_STEP IS NULL AND FAIL_RSN LIKE '압축 해제 실패%';

COMMIT;

-- 확인
-- SELECT SCAN_SN, SCAN_NM, STTS_CD, FAIL_STEP, FAIL_RSN FROM T_SEC_SCAN WHERE STTS_CD = 'FAIL' ORDER BY SCAN_SN DESC;
