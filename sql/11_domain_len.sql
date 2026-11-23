-- ═════════════════════════════════════════════════════════
-- 11. 도메인 데이터 길이 채우기 : 채팅 신청 승인으로 들어온 도메인은 DATA_LEN · DATA_SCALE 이 비어 있었다
--   (2026-11-18 이전 StdRequestService.registerStd 가 DATA_TYPE 만 넣음 → 화면 표시명이 '날짜(8)' 가 아니라 '날짜')
--   DATA_TYPE 의 괄호 안 숫자로 채운다 : VARCHAR(8) → 8, NUMERIC(15,2) → 15 · 2
--   변경 이력(T_JS_STD_DOMAIN) 최신 차수도 같이 채운다. 안 채우면 다음 수정 때 길이까지 바뀐 것으로 비교된다
--   자체 표준(SRC_SE = 'JAS') 중 길이가 빈 행만 고친다. 여러 번 실행해도 결과가 같다
--   상태 : 미적용 (2026-11-18 작성)
-- ═════════════════════════════════════════════════════════
BEGIN;

UPDATE T_STD_DOMAIN
SET DATA_LEN = (SUBSTRING(DATA_TYPE FROM '\((\d+)'))::INTEGER
    , DATA_SCALE = (SUBSTRING(DATA_TYPE FROM '\(\d+\s*,\s*(\d+)\)'))::INTEGER
WHERE SRC_SE = 'JAS'
    AND DATA_LEN IS NULL
    AND DATA_TYPE ~ '\(\d+';

UPDATE T_JS_STD_DOMAIN
SET DATA_LEN = (SUBSTRING(DATA_TYPE FROM '\((\d+)'))::INTEGER
    , DATA_SCALE = (SUBSTRING(DATA_TYPE FROM '\(\d+\s*,\s*(\d+)\)'))::INTEGER
WHERE LTST_YN = 'Y'
    AND DATA_LEN IS NULL
    AND DATA_TYPE ~ '\(\d+';

COMMIT;

-- 확인 : 길이가 빈 자체 도메인 (TEXT · TIMESTAMP 처럼 길이 없는 타입만 남아야 한다)
-- SELECT DMN_ID, DMN_NM, DATA_TYPE, DATA_LEN, DATA_SCALE FROM T_STD_DOMAIN WHERE SRC_SE = 'JAS' AND DATA_LEN IS NULL;
