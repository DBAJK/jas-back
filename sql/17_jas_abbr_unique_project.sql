-- ============================================================
-- 17_jas_abbr_unique_project.sql : 자체 표준 약어 유니크를 프로젝트별로
--   기존 UX_STD_*_JAS_ABBR 는 (UPPER(약어)) WHERE SRC_SE = 'JAS' 로 걸려 있어
--   한 프로젝트가 쓴 약어(AMT, CD, NO …)를 다른 프로젝트가 쓸 수 없었다.
--   화면 · 서버 검사는 프로젝트별로 하므로, 새 프로젝트에서 표준사전 가져오기를 하면 검사는 통과하고 INSERT 에서 실패한다
--   (2026-11-24 확인 : 행정안전부 단어 12건 · 도메인 64건이 1번 프로젝트 약어와 같다)
--   → (PROJECT_ID, UPPER(약어)) 로 바꾼다. 지금 자체 표준 안에서 프로젝트 간 같은 약어는 없어 바로 적용된다
--   (01_std.sql 의 미적용 단계에 같은 문장이 있다. 그 단계를 통째로 적용하지 않아 이 부분만 떼어 낸다)
--   상태 : 미적용 (백엔드 재시작 불필요)
-- ============================================================

BEGIN;

DROP INDEX IF EXISTS UX_STD_WORD_JAS_ABBR;
CREATE UNIQUE INDEX UX_STD_WORD_JAS_ABBR ON T_STD_WORD (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';

DROP INDEX IF EXISTS UX_STD_TERM_JAS_ABBR;
CREATE UNIQUE INDEX UX_STD_TERM_JAS_ABBR ON T_STD_TERM (PROJECT_ID, UPPER(ENG_ABBR_NM)) WHERE SRC_SE = 'JAS';

DROP INDEX IF EXISTS UX_STD_DOMAIN_JAS_ABBR;
CREATE UNIQUE INDEX UX_STD_DOMAIN_JAS_ABBR ON T_STD_DOMAIN (PROJECT_ID, UPPER(DMN_ABBR)) WHERE SRC_SE = 'JAS';

COMMIT;

-- 확인
SELECT INDEXNAME, INDEXDEF FROM PG_INDEXES WHERE INDEXNAME LIKE 'ux_std_%_jas_abbr';
