-- ─────────────────────────────────────────────────────────
-- ERD 편집 화면 (jas-front/src/views/erd/ErdEditor.jsx) 저장용 테이블
--
--   T_ERD                 ERD 문서 (프로젝트 1 : N ERD)
--   ├─ T_ERD_SUBJECT      주제 영역 (배경색 박스)
--   ├─ T_ERD_TABLE        테이블(엔티티) + 캔버스 위치
--   │    └─ T_ERD_COLUMN  컬럼
--   ├─ T_ERD_RELATION     테이블 간 관계선
--   │    └─ T_ERD_RELATION_COLUMN   관계가 잇는 부모 컬럼 ↔ 자식(FK) 컬럼
--   ├─ T_ERD_HISTORY      저장 이력 = 커밋 (저장할 때마다 ERD 전체 스냅샷 + 부모 커밋)
--   └─ T_ERD_BRANCH       브랜치 (이름 + 끝 커밋)
--
--   선행 : project_ddl.sql (T_PROJECT)
--
--   ※ 설계 기준
--   - 화면에서 만드는 id(uuid)를 그대로 PK 로 쓴다 (VARCHAR(36)). 저장할 때 id 를 다시 매기지 않아도 관계(FK)가 그대로 이어진다.
--   - ERD 한 장은 통째로 저장한다 : 저장할 때 하위(주제영역/테이블/컬럼/관계)를 지우고 다시 넣는다 → 하위 테이블은 이력 컬럼을 두지 않고,
--     생성/수정 이력은 T_ERD 에만 둔다.
--   - DBMS, 카디널리티, ON DELETE 처럼 값 목록이 바뀔 수 있는 컬럼은 CHECK 를 걸지 않고 공통코드(코드관리)로 관리한다.
--     (공통코드 예시는 파일 맨 아래 주석)
-- ─────────────────────────────────────────────────────────


-- ─────────────────────────────────────────────────────────
-- 1. ERD 문서
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD (
    ERD_ID      VARCHAR(36)   NOT NULL,
    PROJECT_ID  INTEGER       NOT NULL,
    ERD_NM      VARCHAR(200)  NOT NULL,
    ERD_DC      VARCHAR(2000),
    DBMS_CD     VARCHAR(50)   NOT NULL DEFAULT 'POSTGRESQL',   -- 타겟 DB (공통코드 ERD_DBMS)
    VERSION     INTEGER       NOT NULL DEFAULT 1,              -- 저장할 때마다 +1 (다른 사람이 먼저 저장했는지 확인하는 용도)
    VIEW_X      NUMERIC(12,2) NOT NULL DEFAULT 0,              -- 마지막으로 보던 캔버스 위치/배율
    VIEW_Y      NUMERIC(12,2) NOT NULL DEFAULT 0,
    VIEW_ZOOM   NUMERIC(6,3)  NOT NULL DEFAULT 1,
    DEL_YN      CHAR(1)       NOT NULL DEFAULT 'N',
    CRT_DT      DATE          NOT NULL DEFAULT CURRENT_DATE,
    CREATR_ID   VARCHAR(200),
    MDFCN_DT    DATE          NOT NULL DEFAULT CURRENT_DATE,
    MDFR_ID     VARCHAR(200),
    CONSTRAINT PK_ERD PRIMARY KEY (ERD_ID),
    CONSTRAINT FK_ERD_PROJECT FOREIGN KEY (PROJECT_ID) REFERENCES T_PROJECT (PROJECT_ID),
    CONSTRAINT CK_ERD_DEL_YN CHECK (DEL_YN IN ('Y', 'N'))
);

-- 같은 프로젝트에서 삭제되지 않은 ERD 이름은 중복 불가
CREATE UNIQUE INDEX IF NOT EXISTS UX_ERD_NM ON T_ERD (PROJECT_ID, ERD_NM) WHERE DEL_YN = 'N';
CREATE INDEX IF NOT EXISTS IX_ERD_PROJECT ON T_ERD (PROJECT_ID, DEL_YN);

-- 프로젝트마다 ERD 는 한 장 (상단에서 선택한 프로젝트의 ERD 를 불러오고 저장한다)
CREATE UNIQUE INDEX IF NOT EXISTS UX_ERD_PROJECT ON T_ERD (PROJECT_ID) WHERE DEL_YN = 'N';


-- ─────────────────────────────────────────────────────────
-- 2. 주제 영역 (도메인/MSA 단위로 테이블을 묶는 배경색 박스)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_SUBJECT (
    SUBJECT_ID  VARCHAR(36)   NOT NULL,
    ERD_ID      VARCHAR(36)   NOT NULL,
    SUBJECT_NM  VARCHAR(200)  NOT NULL,
    COLOR       VARCHAR(20),                                   -- ex) #B9D98F
    POS_X       NUMERIC(12,2) NOT NULL DEFAULT 0,
    POS_Y       NUMERIC(12,2) NOT NULL DEFAULT 0,
    WIDTH       NUMERIC(12,2) NOT NULL DEFAULT 400,
    HEIGHT      NUMERIC(12,2) NOT NULL DEFAULT 300,
    CONSTRAINT PK_ERD_SUBJECT PRIMARY KEY (SUBJECT_ID),
    CONSTRAINT FK_ERD_SUBJECT_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS IX_ERD_SUBJECT_ERD ON T_ERD_SUBJECT (ERD_ID);


-- ─────────────────────────────────────────────────────────
-- 3. 테이블(엔티티)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_TABLE (
    TABLE_ID      VARCHAR(36)   NOT NULL,
    ERD_ID        VARCHAR(36)   NOT NULL,
    SUBJECT_ID    VARCHAR(36),                                 -- 속한 주제 영역 (없으면 NULL)
    TABLE_NM      VARCHAR(128)  NOT NULL,                      -- 물리명
    TABLE_LGC_NM  VARCHAR(200),                                -- 논리명(코멘트)
    TABLE_DC      VARCHAR(2000),
    POS_X         NUMERIC(12,2) NOT NULL DEFAULT 0,            -- 캔버스 위치
    POS_Y         NUMERIC(12,2) NOT NULL DEFAULT 0,
    COLOR         VARCHAR(20),
    CONSTRAINT PK_ERD_TABLE PRIMARY KEY (TABLE_ID),
    CONSTRAINT FK_ERD_TABLE_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_TABLE_SUBJECT FOREIGN KEY (SUBJECT_ID) REFERENCES T_ERD_SUBJECT (SUBJECT_ID) ON DELETE SET NULL,
    CONSTRAINT UX_ERD_TABLE_NM UNIQUE (ERD_ID, TABLE_NM)       -- 한 ERD 안에서 같은 이름의 테이블은 만들 수 없다
);

CREATE INDEX IF NOT EXISTS IX_ERD_TABLE_ERD ON T_ERD_TABLE (ERD_ID);
CREATE INDEX IF NOT EXISTS IX_ERD_TABLE_SUBJECT ON T_ERD_TABLE (SUBJECT_ID);


-- ─────────────────────────────────────────────────────────
-- 4. 컬럼
--    FK_YN = 'Y' 인 컬럼은 관계선을 이을 때 자식 테이블에 자동으로 만들어진 컬럼
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_COLUMN (
    COLUMN_ID      VARCHAR(36)  NOT NULL,
    TABLE_ID       VARCHAR(36)  NOT NULL,
    COLUMN_NM      VARCHAR(128) NOT NULL,                      -- 물리명
    COLUMN_LGC_NM  VARCHAR(200),                               -- 논리명(코멘트)
    COLUMN_DC      VARCHAR(2000),
    DATA_TYPE      VARCHAR(50)  NOT NULL,                      -- ex) VARCHAR, BIGINT
    DATA_LEN       VARCHAR(30),                                -- ex) 200 / 10,2
    PK_YN          CHAR(1)      NOT NULL DEFAULT 'N',
    NN_YN          CHAR(1)      NOT NULL DEFAULT 'N',          -- NOT NULL (PK 는 항상 'Y')
    UQ_YN          CHAR(1)      NOT NULL DEFAULT 'N',
    AI_YN          CHAR(1)      NOT NULL DEFAULT 'N',          -- AUTO INCREMENT
    FK_YN          CHAR(1)      NOT NULL DEFAULT 'N',
    DEFAULT_VAL    VARCHAR(500),
    COLUMN_ORD     INTEGER      NOT NULL DEFAULT 1,            -- 테이블 안에서의 컬럼 순서
    CONSTRAINT PK_ERD_COLUMN PRIMARY KEY (COLUMN_ID),
    CONSTRAINT FK_ERD_COLUMN_TABLE FOREIGN KEY (TABLE_ID) REFERENCES T_ERD_TABLE (TABLE_ID) ON DELETE CASCADE,
    CONSTRAINT UX_ERD_COLUMN_NM UNIQUE (TABLE_ID, COLUMN_NM),
    CONSTRAINT CK_ERD_COLUMN_YN CHECK (
        PK_YN IN ('Y', 'N') AND NN_YN IN ('Y', 'N') AND UQ_YN IN ('Y', 'N') AND AI_YN IN ('Y', 'N') AND FK_YN IN ('Y', 'N')
    ),
    CONSTRAINT CK_ERD_COLUMN_PK_NN CHECK (PK_YN = 'N' OR NN_YN = 'Y')
);

CREATE INDEX IF NOT EXISTS IX_ERD_COLUMN_TABLE ON T_ERD_COLUMN (TABLE_ID, COLUMN_ORD);


-- ─────────────────────────────────────────────────────────
-- 5. 관계(관계선) : 부모 테이블 → 자식 테이블
--    같은 테이블끼리(PARENT = CHILD)의 자기 참조도 허용
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_RELATION (
    REL_ID              VARCHAR(36)  NOT NULL,
    ERD_ID              VARCHAR(36)  NOT NULL,
    PARENT_TABLE_ID     VARCHAR(36)  NOT NULL,
    CHILD_TABLE_ID      VARCHAR(36)  NOT NULL,
    REL_NM              VARCHAR(128),                          -- FK 제약 이름 (DDL 생성 시 사용)
    SOURCE_HANDLE       VARCHAR(10),                           -- 관계선이 부모 테이블의 어느 쪽 연결점에 붙는지 (l / r)
    TARGET_HANDLE       VARCHAR(10),                           -- 자식 테이블 쪽 연결점 (l / r)
    IDENTIFYING_YN      CHAR(1)      NOT NULL DEFAULT 'N',     -- 'Y' 식별(실선: 부모 키를 자식 PK 로), 'N' 비식별(점선)
    CARDINALITY_CD      VARCHAR(20)  NOT NULL DEFAULT '1:N',   -- 1:1 / 1:N / N:M (공통코드 ERD_CARDINALITY)
    PARENT_OPTIONAL_YN  CHAR(1)      NOT NULL DEFAULT 'N',     -- 'Y' 이면 자식의 FK 컬럼이 NULL 허용 (선택적 관계)
    ON_DELETE_CD        VARCHAR(20)  NOT NULL DEFAULT 'NO ACTION',   -- 공통코드 ERD_FK_ACTION
    ON_UPDATE_CD        VARCHAR(20)  NOT NULL DEFAULT 'NO ACTION',
    CONSTRAINT PK_ERD_RELATION PRIMARY KEY (REL_ID),
    CONSTRAINT FK_ERD_RELATION_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_RELATION_PARENT FOREIGN KEY (PARENT_TABLE_ID) REFERENCES T_ERD_TABLE (TABLE_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_RELATION_CHILD FOREIGN KEY (CHILD_TABLE_ID) REFERENCES T_ERD_TABLE (TABLE_ID) ON DELETE CASCADE,
    CONSTRAINT CK_ERD_RELATION_YN CHECK (IDENTIFYING_YN IN ('Y', 'N') AND PARENT_OPTIONAL_YN IN ('Y', 'N')),
    CONSTRAINT CK_ERD_RELATION_IDENT CHECK (IDENTIFYING_YN = 'N' OR PARENT_OPTIONAL_YN = 'N')   -- 식별 관계의 부모는 필수
);

CREATE INDEX IF NOT EXISTS IX_ERD_RELATION_ERD ON T_ERD_RELATION (ERD_ID);
CREATE INDEX IF NOT EXISTS IX_ERD_RELATION_PARENT ON T_ERD_RELATION (PARENT_TABLE_ID);
CREATE INDEX IF NOT EXISTS IX_ERD_RELATION_CHILD ON T_ERD_RELATION (CHILD_TABLE_ID);


-- ─────────────────────────────────────────────────────────
-- 6. 관계 컬럼 : 부모의 어떤 컬럼이 자식의 어떤 FK 컬럼으로 들어갔는지 (복합 키 지원)
--    부모 컬럼 / 자식 컬럼이 각각 부모 / 자식 테이블 소속인지는 저장할 때 서버에서 확인한다
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_RELATION_COLUMN (
    REL_ID            VARCHAR(36) NOT NULL,
    PARENT_COLUMN_ID  VARCHAR(36) NOT NULL,
    CHILD_COLUMN_ID   VARCHAR(36) NOT NULL,
    COLUMN_ORD        INTEGER     NOT NULL DEFAULT 1,
    CONSTRAINT PK_ERD_RELATION_COLUMN PRIMARY KEY (REL_ID, PARENT_COLUMN_ID),
    CONSTRAINT FK_ERD_REL_COL_REL FOREIGN KEY (REL_ID) REFERENCES T_ERD_RELATION (REL_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_REL_COL_PARENT FOREIGN KEY (PARENT_COLUMN_ID) REFERENCES T_ERD_COLUMN (COLUMN_ID) ON DELETE CASCADE,
    CONSTRAINT FK_ERD_REL_COL_CHILD FOREIGN KEY (CHILD_COLUMN_ID) REFERENCES T_ERD_COLUMN (COLUMN_ID) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS IX_ERD_REL_COL_CHILD ON T_ERD_RELATION_COLUMN (CHILD_COLUMN_ID);


-- ─────────────────────────────────────────────────────────
-- 7. 저장 이력 = 커밋 : 저장할 때마다 그 시점의 ERD 전체를 통째로 한 줄 남긴다 (Git 커밋처럼 부모를 가리킨다)
--    SNAPSHOT 은 화면이 불러오는 형식 그대로의 JSON ({ dbmsCd, subjects, tables:[{columns}], relations:[{columns}] })
--    PARENT_ID       바로 앞 커밋 (맨 처음 커밋은 NULL)
--    MERGE_PARENT_ID 머지 커밋일 때 합쳐 들어온 쪽의 끝 커밋 (일반 커밋은 NULL)
--    VERSION         ERD 안에서의 커밋 번호 (브랜치와 관계없이 1, 2, 3 …). 부모는 항상 자식보다 번호가 작다
--    부모 / 브랜치 컬럼에는 FK 를 걸지 않는다 : 커밋은 지우지 않고 서버가 연결을 관리한다 (ERD 를 지우면 함께 지워진다)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_HISTORY (
    HISTORY_ID      VARCHAR(36)   NOT NULL,
    ERD_ID          VARCHAR(36)   NOT NULL,
    PARENT_ID       VARCHAR(36),
    MERGE_PARENT_ID VARCHAR(36),
    BRANCH_ID       VARCHAR(36),                                   -- 이 커밋을 만든 브랜치
    VERSION         INTEGER       NOT NULL,
    MEMO         VARCHAR(500),                                     -- 저장할 때 남긴 메모 (선택)
    SUBJECT_CNT  INTEGER       NOT NULL DEFAULT 0,                 -- 목록에 보여 줄 요약
    TABLE_CNT    INTEGER       NOT NULL DEFAULT 0,
    RELATION_CNT INTEGER       NOT NULL DEFAULT 0,
    SNAPSHOT     TEXT          NOT NULL,
    CRT_DT       TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CREATR_ID    VARCHAR(200),
    CONSTRAINT PK_ERD_HISTORY PRIMARY KEY (HISTORY_ID),
    CONSTRAINT FK_ERD_HISTORY_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT UX_ERD_HISTORY_VERSION UNIQUE (ERD_ID, VERSION)
);

-- 이전 버전으로 T_ERD_HISTORY 를 이미 만들었다면 (몇 번 실행해도 안전)
ALTER TABLE T_ERD_HISTORY ADD COLUMN IF NOT EXISTS PARENT_ID VARCHAR(36);
ALTER TABLE T_ERD_HISTORY ADD COLUMN IF NOT EXISTS MERGE_PARENT_ID VARCHAR(36);
ALTER TABLE T_ERD_HISTORY ADD COLUMN IF NOT EXISTS BRANCH_ID VARCHAR(36);


-- ─────────────────────────────────────────────────────────
-- 8. 브랜치 : 이름 붙은 "커밋의 끝(HEAD)". main 브랜치는 ERD 마다 하나이고 삭제할 수 없다
--    main 의 현재 내용은 T_ERD_TABLE 등에 펼쳐져 있고, 다른 브랜치의 내용은 HEAD 커밋의 SNAPSHOT 으로만 보관한다
--    main 브랜치와 기존 이력은 서버가 처음 열 때 자동으로 만든다 (별도 이전 작업 불필요)
-- ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS T_ERD_BRANCH (
    BRANCH_ID       VARCHAR(36)   NOT NULL,
    ERD_ID          VARCHAR(36)   NOT NULL,
    BRANCH_NM       VARCHAR(50)   NOT NULL,
    HEAD_COMMIT_ID  VARCHAR(36),                                   -- 이 브랜치의 끝 커밋 (저장할 때마다 바뀐다)
    MAIN_YN         CHAR(1)       NOT NULL DEFAULT 'N',
    CRT_DT          TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CREATR_ID       VARCHAR(200),
    CONSTRAINT PK_ERD_BRANCH PRIMARY KEY (BRANCH_ID),
    CONSTRAINT FK_ERD_BRANCH_ERD FOREIGN KEY (ERD_ID) REFERENCES T_ERD (ERD_ID) ON DELETE CASCADE,
    CONSTRAINT UX_ERD_BRANCH_NM UNIQUE (ERD_ID, BRANCH_NM),
    CONSTRAINT CK_ERD_BRANCH_MAIN CHECK (MAIN_YN IN ('Y', 'N'))
);

-- erd_version_ddl.sql(설계안)로 T_ERD_BRANCH 를 이미 만들었다면 위 CREATE 는 건너뛰어지므로 아래로 맞춘다 (몇 번 실행해도 안전)
--   · MAIN_YN 컬럼이 없다
--   · HEAD_COMMIT_ID 가 T_ERD_COMMIT 을 가리키는 FK 가 걸려 있다 → 지금 구조의 커밋은 T_ERD_HISTORY 이므로 FK 를 푼다
ALTER TABLE T_ERD_BRANCH ADD COLUMN IF NOT EXISTS MAIN_YN CHAR(1) NOT NULL DEFAULT 'N';
ALTER TABLE T_ERD_BRANCH DROP CONSTRAINT IF EXISTS FK_ERD_BRANCH_HEAD;
ALTER TABLE T_ERD_BRANCH DROP CONSTRAINT IF EXISTS CK_ERD_BRANCH_MAIN;
ALTER TABLE T_ERD_BRANCH ADD CONSTRAINT CK_ERD_BRANCH_MAIN CHECK (MAIN_YN IN ('Y', 'N'));

CREATE UNIQUE INDEX IF NOT EXISTS UX_ERD_BRANCH_MAIN ON T_ERD_BRANCH (ERD_ID) WHERE MAIN_YN = 'Y';


-- ─────────────────────────────────────────────────────────
-- 이전 버전으로 이미 테이블을 만들었다면 아래를 실행 (VERSION / 연결점 컬럼 / 프로젝트당 1장 제약 추가)
-- ─────────────────────────────────────────────────────────
-- ALTER TABLE T_ERD ADD COLUMN IF NOT EXISTS VERSION INTEGER NOT NULL DEFAULT 1;
-- ALTER TABLE T_ERD_RELATION ADD COLUMN IF NOT EXISTS SOURCE_HANDLE VARCHAR(10);
-- ALTER TABLE T_ERD_RELATION ADD COLUMN IF NOT EXISTS TARGET_HANDLE VARCHAR(10);
-- CREATE UNIQUE INDEX IF NOT EXISTS UX_ERD_PROJECT ON T_ERD (PROJECT_ID) WHERE DEL_YN = 'N';


-- ─────────────────────────────────────────────────────────
-- (참고) 공통코드 초기 데이터 — 코드관리 화면에서 등록해도 된다. 필요하면 주석을 풀어서 실행
--   선행 : code_dtl_ddl.sql (T_CODE_DTL)
-- ─────────────────────────────────────────────────────────
-- INSERT INTO T_CODE (CODE_ID, CODE_NM, CODE_DC, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
-- SELECT v.id, v.nm, v.dc, CURRENT_DATE, 'system', CURRENT_DATE, 'system'
-- FROM (VALUES
--     ('ERD_DBMS',        'ERD 대상 DB',     'ERD 가 만들어질 DBMS'),
--     ('ERD_CARDINALITY', 'ERD 카디널리티',  '관계의 대응 수'),
--     ('ERD_FK_ACTION',   'ERD FK 동작',     'ON DELETE / ON UPDATE 동작')
-- ) AS v(id, nm, dc)
-- WHERE NOT EXISTS (SELECT 1 FROM T_CODE c WHERE c.CODE_ID = v.id);
--
-- INSERT INTO T_CODE_DTL (CODE_ID, DTL_CODE_ID, DTL_CODE_NM, SORT_ORD, CREATR_ID, MDFR_ID) VALUES
--     ('ERD_DBMS', 'POSTGRESQL', 'PostgreSQL', 1, 'system', 'system'),
--     ('ERD_DBMS', 'MYSQL',      'MySQL',      2, 'system', 'system'),
--     ('ERD_CARDINALITY', '1:1', '1 : 1', 1, 'system', 'system'),
--     ('ERD_CARDINALITY', '1:N', '1 : N', 2, 'system', 'system'),
--     ('ERD_CARDINALITY', 'N:M', 'N : M', 3, 'system', 'system'),
--     ('ERD_FK_ACTION', 'NO ACTION', 'NO ACTION', 1, 'system', 'system'),
--     ('ERD_FK_ACTION', 'CASCADE',   'CASCADE',   2, 'system', 'system'),
--     ('ERD_FK_ACTION', 'SET NULL',  'SET NULL',  3, 'system', 'system'),
--     ('ERD_FK_ACTION', 'RESTRICT',  'RESTRICT',  4, 'system', 'system')
-- ON CONFLICT (CODE_ID, DTL_CODE_ID) DO NOTHING;
