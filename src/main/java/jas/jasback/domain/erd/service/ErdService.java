package jas.jasback.domain.erd.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jas.jasback.com.BaseMap;
import jas.jasback.domain.erd.dao.ErdDao;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static jas.jasback.com.utilQuery.updateQuery;

/**
 * ERD 저장 / 불러오기 / 커밋 그래프 / 브랜치
 *
 * - 저장 한 번이 커밋 한 개이다 (그 시점의 ERD 전체 스냅샷 + 부모 커밋).
 * - 브랜치는 이름 붙은 "끝 커밋(HEAD)". main 브랜치의 현재 내용은 T_ERD_TABLE 등에 펼쳐서 두고(다른 기능이 바로 쓰도록),
 *   다른 브랜치의 내용은 HEAD 커밋의 스냅샷으로만 보관한다.
 * - 저장할 때 화면이 알고 있는 브랜치 끝 커밋(headCommitId)과 서버의 것이 다르면, 그 사이 다른 사람이 저장한 것이므로 막는다.
 */
@Service
@RequiredArgsConstructor
public class ErdService {
    // 컬럼 타입 : VARCHAR · DOUBLE PRECISION · CHAR(36) · NUMERIC(12,2) · INT[] 같은 모양. 길이 : 10 · 12,2
    private static final java.util.regex.Pattern DATA_TYPE = java.util.regex.Pattern.compile("^[A-Za-z][A-Za-z0-9_ ]*(\\(\\d+(\\s*,\\s*\\d+)?\\))?(\\[\\])?$");
    private static final java.util.regex.Pattern DATA_LEN = java.util.regex.Pattern.compile("^\\d+(\\s*,\\s*\\d+)?$");
    private static final int INSERT_CHUNK = 500;   // 한 번에 넣는 행 수 (바인드 파라미터 한도를 넘지 않도록)
    private static final String CONFLICT_MESSAGE = "다른 사용자가 먼저 저장했거나 ERD 가 변경되었습니다. 화면을 새로고침한 뒤 다시 시도해 주세요.";
    private static final int MEMO_MAX_LENGTH = 200;
    private static final int BRANCH_NM_MAX_LENGTH = 50;
    private static final String MAIN_BRANCH_NM = "main";

    private final ErdDao erdDao;
    private final ErdStandardService erdStandard;
    private final ObjectMapper objectMapper;

    // 저장할 내용을 테이블에 넣을 행으로 바꾼 것 (값은 정리가 끝난 상태)
    private record Rows(List<BaseMap> subjects, List<BaseMap> tables, List<BaseMap> columns,
                        List<BaseMap> relations, List<BaseMap> relationColumns) {
    }

    // ───────── 불러오기 ─────────
    // 프로젝트의 ERD. branchId 가 없으면 main 브랜치. 아직 저장된 ERD 가 없으면 빈 객체
    @Transactional   // main 브랜치가 아직 없는 이전 ERD 는 처음 열 때 main 브랜치와 첫 커밋을 만든다
    public BaseMap getErd(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        if (erd == null) {
            return new BaseMap();
        }

        String erdId = String.valueOf(erd.get("erdId"));
        BaseMap branch = resolveBranch(erd, text(body.get("branchId")));

        BaseMap graph;
        Object dbmsCd;
        if (isMain(branch)) {
            graph = loadGraph(erdId);
            dbmsCd = erd.get("dbmsCd");
        } else {
            Map<String, Object> snapshot = readSnapshot(erdId, text(branch.get("headCommitId")));
            graph = new BaseMap()
                    .set("subjects", snapshot.get("subjects"))
                    .set("tables", snapshot.get("tables"))
                    .set("relations", snapshot.get("relations"));
            dbmsCd = snapshot.get("dbmsCd");
        }

        return graph
                .set("erdId", erdId)
                .set("branchId", branch.get("branchId"))
                .set("branchNm", branch.get("branchNm"))
                .set("mainYn", branch.get("mainYn"))
                .set("headCommitId", branch.get("headCommitId"))
                .set("dbmsCd", dbmsCd);
    }

    // main 브랜치의 현재 내용 (주제 영역 / 테이블+컬럼 / 관계+관계 컬럼)
    private BaseMap loadGraph(Object erdId) {
        BaseMap key = new BaseMap().set("erdId", erdId);
        Map<Object, List<BaseMap>> columnsByTable = groupBy(erdDao.selectErdColumnList(key), "tableId");
        Map<Object, List<BaseMap>> columnsByRelation = groupBy(erdDao.selectErdRelationColumnList(key), "relId");

        List<BaseMap> subjects = erdDao.selectErdSubjectList(key);

        List<BaseMap> tables = erdDao.selectErdTableList(key);
        tables.forEach((table) -> table.set("columns", columnsByTable.getOrDefault(table.get("tableId"), new ArrayList<>())));

        List<BaseMap> relations = erdDao.selectErdRelationList(key);
        relations.forEach((relation) -> relation.set("columns", columnsByRelation.getOrDefault(relation.get("relId"), new ArrayList<>())));

        return new BaseMap()
                .set("subjects", subjects)
                .set("tables", tables)
                .set("relations", relations);
    }

    // ───────── 커밋 그래프 ─────────
    // 브랜치 목록 + 커밋 목록(스냅샷 제외). 어떤 브랜치의 끝에서도 이어지지 않는 커밋(지운 브랜치에만 있던 것)은 싣지 않는다
    @Transactional
    public BaseMap getErdGraph(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        if (erd == null) {
            return new BaseMap().set("branches", new ArrayList<>()).set("commits", new ArrayList<>());
        }

        BaseMap key = new BaseMap().set("erdId", erd.get("erdId"));
        ensureMainBranch(erd);
        List<BaseMap> branches = erdDao.selectErdBranchList(key);

        List<BaseMap> all = erdDao.selectErdHistoryList(key);
        Map<Object, BaseMap> byId = new HashMap<>();
        all.forEach((commit) -> byId.put(commit.get("historyId"), commit));

        Set<Object> reachable = new HashSet<>();
        Deque<Object> stack = new ArrayDeque<>();
        branches.forEach((branch) -> {
            if (branch.get("headCommitId") != null) stack.push(branch.get("headCommitId"));
        });
        while (!stack.isEmpty()) {
            Object id = stack.pop();
            BaseMap commit = byId.get(id);
            if (commit == null || !reachable.add(id)) continue;
            if (commit.get("parentId") != null) stack.push(commit.get("parentId"));
            if (commit.get("mergeParentId") != null) stack.push(commit.get("mergeParentId"));
        }

        List<BaseMap> commits = all.stream().filter((commit) -> reachable.contains(commit.get("historyId"))).toList();
        return new BaseMap().set("branches", branches).set("commits", commits);
    }

    // 커밋 한 건의 스냅샷 : 화면이 ERD 를 불러올 때 받는 것과 같은 형식으로 돌려준다
    public BaseMap getErdHistory(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        String historyId = text(body.get("historyId"));
        if (erd == null || historyId == null) {
            throw new IllegalArgumentException("저장 이력을 찾을 수 없습니다.");
        }

        String erdId = String.valueOf(erd.get("erdId"));
        BaseMap history = erdDao.selectErdHistory(new BaseMap().set("erdId", erdId).set("historyId", historyId));
        if (history == null) {
            throw new IllegalArgumentException("저장 이력을 찾을 수 없습니다.");
        }

        return new BaseMap()
                .set("historyId", history.get("historyId"))
                .set("version", history.get("version"))
                .set("memo", history.get("memo"))
                .set("snapshot", readSnapshot(erdId, historyId));
    }

    // 두 커밋(fromId → toId)을 비교해 달라진 테이블 / 관계 / 주제 영역을 알려 준다. DB 는 바꾸지 않는다
    //   fromId 가 이전, toId 가 이후 (호출하는 쪽이 오래된 커밋을 fromId 로 준다)
    public BaseMap compareErd(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        String fromId = text(body.get("fromId"));
        String toId = text(body.get("toId"));
        if (erd == null || fromId == null || toId == null) {
            throw new IllegalArgumentException("비교할 저장 이력을 찾을 수 없습니다.");
        }

        String erdId = String.valueOf(erd.get("erdId"));
        Map<String, Object> from = readSnapshot(erdId, fromId);
        Map<String, Object> to = readSnapshot(erdId, toId);
        return new BaseMap()
                .set("fromId", fromId)
                .set("toId", toId)
                .set("fromSnapshot", from)
                .set("toSnapshot", to)
                .set("changes", ErdMerger.diff(from, to));
    }

    // ───────── 브랜치 ─────────
    // 커밋(commitId) 위치에서 새 브랜치를 만든다
    @Transactional
    public BaseMap createBranch(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        if (erd == null) {
            throw new IllegalArgumentException("저장된 ERD 가 없습니다. 먼저 저장해 주세요.");
        }

        String branchNm = text(body.get("branchNm"));
        String commitId = text(body.get("commitId"));
        if (branchNm == null) {
            throw new IllegalArgumentException("브랜치 이름을 입력해 주세요.");
        }
        if (branchNm.length() > BRANCH_NM_MAX_LENGTH) {
            throw new IllegalArgumentException("브랜치 이름은 " + BRANCH_NM_MAX_LENGTH + "자 이하로 입력해 주세요.");
        }

        String erdId = String.valueOf(erd.get("erdId"));
        erdDao.lockErd(new BaseMap().set("erdId", erdId));
        ensureMainBranch(erd);

        if (commitId == null || erdDao.selectErdCommit(new BaseMap().set("erdId", erdId).set("historyId", commitId)) == null) {
            throw new IllegalArgumentException("브랜치를 만들 커밋을 찾을 수 없습니다.");
        }
        if (erdDao.selectErdBranchByName(new BaseMap().set("erdId", erdId).set("branchNm", branchNm)) != null) {
            throw new IllegalArgumentException("같은 이름의 브랜치가 이미 있습니다. (" + branchNm + ")");
        }

        String branchId = UUID.randomUUID().toString();
        erdDao.insertErdBranch(updateQuery(new BaseMap()
                .set("branchId", branchId)
                .set("erdId", erdId)
                .set("branchNm", branchNm)
                .set("headCommitId", commitId)
                .set("mainYn", "N")));

        return erdDao.selectErdBranch(new BaseMap().set("erdId", erdId).set("branchId", branchId));
    }

    // 브랜치를 지운다 (커밋은 남는다). main 브랜치는 지울 수 없다
    @Transactional
    public BaseMap deleteBranch(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        String branchId = text(body.get("branchId"));
        if (erd == null || branchId == null) {
            throw new IllegalArgumentException("브랜치를 찾을 수 없습니다.");
        }

        BaseMap key = new BaseMap().set("erdId", erd.get("erdId")).set("branchId", branchId);
        BaseMap branch = erdDao.selectErdBranch(key);
        if (branch == null) {
            throw new IllegalArgumentException("브랜치를 찾을 수 없습니다.");
        }
        if (isMain(branch)) {
            throw new IllegalArgumentException("main 브랜치는 삭제할 수 없습니다.");
        }

        erdDao.deleteErdBranch(key);
        return new BaseMap().set("branchId", branchId);
    }

    // ───────── 머지 ─────────
    // 커밋(sourceCommitId)의 변경을 현재 브랜치에 합친 결과를 계산한다. DB 는 바꾸지 않는다 :
    // 화면이 결과를 올려 놓고 확인한 뒤 저장하면 그때 머지 커밋(부모 둘)이 된다.
    //   alreadyMerged = 이미 현재 브랜치에 들어 있는 커밋
    //   conflicts     = 풀어야 할 충돌 (resolutions 로 id → OURS / THEIRS 를 주면 풀린다). 하나라도 남으면 snapshot 은 없다
    //   warnings      = 합친 결과에서 앞뒤가 맞지 않아 제외했거나 확인이 필요한 것
    //   positionDiffs = 양쪽이 같은 테이블을 서로 다른 곳으로 옮긴 것 (화면이 두 위치를 보여 주고 고르게 한다)
    @Transactional   // main 브랜치가 아직 없는 이전 ERD 라면 resolveBranch 가 만들 수 있어 읽기 전용으로 두지 않는다
    public BaseMap mergeErd(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        if (erd == null) {
            throw new IllegalArgumentException("저장된 ERD 가 없습니다.");
        }

        String erdId = String.valueOf(erd.get("erdId"));
        BaseMap branch = resolveBranch(erd, text(body.get("branchId")));
        String oursId = text(branch.get("headCommitId"));
        if (!Objects.equals(text(body.get("headCommitId")), oursId)) {
            throw new IllegalStateException(CONFLICT_MESSAGE);
        }

        String theirsId = text(body.get("sourceCommitId"));
        if (oursId == null || theirsId == null
                || erdDao.selectErdCommit(new BaseMap().set("erdId", erdId).set("historyId", theirsId)) == null) {
            throw new IllegalArgumentException("합칠 커밋을 찾을 수 없습니다.");
        }

        // 커밋 연결(부모)만 읽어서 공통 조상을 찾는다
        Map<String, BaseMap> commits = new HashMap<>();
        erdDao.selectErdHistoryList(new BaseMap().set("erdId", erdId))
                .forEach((commit) -> commits.put(String.valueOf(commit.get("historyId")), commit));
        Set<String> oursAncestors = ancestors(commits, oursId);
        if (oursAncestors.contains(theirsId)) {
            return new BaseMap().set("alreadyMerged", true);   // 합칠 커밋이 이미 현재 브랜치의 역사 안에 있다
        }

        // 현재 브랜치의 끝이 합칠 커밋의 조상이면 (현재 브랜치가 그 뒤로 아무것도 안 바뀌었으면) Git 처럼 fast-forward :
        //   새 커밋을 만들지 않고 브랜치 끝만 그 커밋으로 옮긴다 (forwardBranch)
        Set<String> theirsAncestors = ancestors(commits, theirsId);
        if (theirsAncestors.contains(oursId)) {
            return new BaseMap().set("alreadyMerged", false).set("fastForward", true).set("sourceCommitId", theirsId)
                    .set("standardViolations", isMain(branch) ? violationsOf(body, readSnapshot(erdId, theirsId)) : new ArrayList<>());
        }

        String baseId = null;
        for (String id : theirsAncestors) {
            if (oursAncestors.contains(id)
                    && (baseId == null || version(commits, id) > version(commits, baseId))) {
                baseId = id;   // 공통 조상 중 가장 나중 것 (후손은 항상 번호가 크다)
            }
        }

        Map<String, Object> base = baseId == null ? new HashMap<>() : readSnapshot(erdId, baseId);
        Map<String, Object> ours = readSnapshot(erdId, oursId);
        Map<String, Object> theirs = readSnapshot(erdId, theirsId);

        // id → "OURS" / "THEIRS" (그 쪽 그대로) 또는 테이블 객체 (화면에서 컬럼을 골라 합치거나 고친 결과)
        Map<String, Object> resolutions = new HashMap<>();
        if (body.get("resolutions") instanceof Map<?, ?> given) {
            given.forEach((id, resolution) -> resolutions.put(String.valueOf(id), resolution));
        }

        ErdMerger.Result result = ErdMerger.merge(base, ours, theirs, resolutions);
        return new BaseMap()
                .set("alreadyMerged", false)
                .set("baseCommitId", baseId)
                .set("sourceCommitId", theirsId)
                .set("conflicts", result.conflicts())
                .set("warnings", result.warnings())
                .set("positionDiffs", result.positionDiffs())
                .set("subjectDiffs", result.subjectDiffs())
                .set("standardViolations", isMain(branch) && result.snapshot() != null ? violationsOf(body, result.snapshot()) : new ArrayList<>())
                .set("snapshot", result.snapshot());
    }

    // 합친 결과(스냅샷)에 들어 있는 표준 외 컬럼 : main 에 합칠 때만 쓴다
    private List<BaseMap> violationsOf(BaseMap body, Map<String, Object> snapshot) {
        return erdStandard.findViolations(text(body.get("projectId")), rows(snapshot.get("tables")));
    }

    // fast-forward : 브랜치 끝을 합칠 커밋으로 옮긴다 (새 커밋 없음). 현재 끝이 그 커밋의 조상일 때만 할 수 있다.
    //   main 브랜치는 그 커밋의 내용으로 T_ERD_TABLE 등도 함께 바꾼다
    @Transactional
    public BaseMap forwardBranch(BaseMap body) {
        BaseMap erd = erdDao.selectErdByProject(body);
        if (erd == null) {
            throw new IllegalArgumentException("저장된 ERD 가 없습니다.");
        }

        String erdId = String.valueOf(erd.get("erdId"));
        erdDao.lockErd(new BaseMap().set("erdId", erdId));
        erd = erdDao.selectErdByProject(body);   // 잠근 뒤 최신 버전으로 다시 읽는다

        BaseMap branch = resolveBranch(erd, text(body.get("branchId")));
        String oursId = text(branch.get("headCommitId"));
        if (!Objects.equals(text(body.get("headCommitId")), oursId)) {
            throw new IllegalStateException(CONFLICT_MESSAGE);
        }

        String theirsId = text(body.get("sourceCommitId"));
        if (oursId == null || theirsId == null
                || erdDao.selectErdCommit(new BaseMap().set("erdId", erdId).set("historyId", theirsId)) == null) {
            throw new IllegalArgumentException("합칠 커밋을 찾을 수 없습니다.");
        }

        Map<String, BaseMap> commits = new HashMap<>();
        erdDao.selectErdHistoryList(new BaseMap().set("erdId", erdId))
                .forEach((commit) -> commits.put(String.valueOf(commit.get("historyId")), commit));
        if (theirsId.equals(oursId) || !ancestors(commits, theirsId).contains(oursId)) {
            throw new IllegalArgumentException("fast-forward 로 합칠 수 없는 커밋입니다. 머지를 이용해 주세요.");
        }

        if (isMain(branch)) {
            Map<String, Object> snapshot = readSnapshot(erdId, theirsId);
            erdStandard.requireCompliant(text(body.get("projectId")), rows(snapshot.get("tables")), "합칠");
            String dbmsCd = text(snapshot.get("dbmsCd")) == null ? "POSTGRESQL" : text(snapshot.get("dbmsCd"));
            replaceMainContent(erdId, ((Number) erd.get("version")).intValue(), dbmsCd,
                    buildRows(rows(snapshot.get("subjects")), rows(snapshot.get("tables")), rows(snapshot.get("relations"))));
        }
        erdDao.updateErdBranchHead(new BaseMap().set("branchId", branch.get("branchId")).set("headCommitId", theirsId));

        return new BaseMap()
                .set("erdId", erdId)
                .set("branchId", branch.get("branchId"))
                .set("branchNm", branch.get("branchNm"))
                .set("mainYn", branch.get("mainYn"))
                .set("headCommitId", theirsId);
    }

    // 커밋 자신과 그 모든 조상 (부모 / 머지 부모를 따라간다)
    private Set<String> ancestors(Map<String, BaseMap> commits, String start) {
        Set<String> seen = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(start);
        while (!stack.isEmpty()) {
            String id = stack.pop();
            BaseMap commit = commits.get(id);
            if (commit == null || !seen.add(id)) continue;
            if (commit.get("parentId") != null) stack.push(String.valueOf(commit.get("parentId")));
            if (commit.get("mergeParentId") != null) stack.push(String.valueOf(commit.get("mergeParentId")));
        }
        return seen;
    }

    private int version(Map<String, BaseMap> commits, String id) {
        return ((Number) commits.get(id).get("version")).intValue();
    }

    // ───────── 저장 : 현재 브랜치에 커밋 한 개를 남긴다 ─────────
    @Transactional
    public BaseMap saveErd(BaseMap body) {
        String projectId = text(body.get("projectId"));
        if (projectId == null) {
            throw new IllegalArgumentException("프로젝트를 선택해 주세요.");
        }

        List<Map<String, Object>> subjects = rows(body.get("subjects"));
        List<Map<String, Object>> tables = rows(body.get("tables"));
        List<Map<String, Object>> relations = rows(body.get("relations"));
        validate(subjects, tables, relations);

        String dbmsCd = text(body.get("dbmsCd")) == null ? "POSTGRESQL" : text(body.get("dbmsCd"));
        BaseMap query = updateQuery(new BaseMap().set("projectId", projectId).set("dbmsCd", dbmsCd));

        String requestBranchId = text(body.get("branchId"));
        String clientHead = text(body.get("headCommitId"));   // 화면이 불러올 때 알고 있던 브랜치 끝 커밋

        BaseMap erd = erdDao.selectErdByProject(query);
        String erdId;
        BaseMap branch;

        if (erd == null) {
            // 이 프로젝트의 첫 저장 : ERD 와 main 브랜치를 만든다
            if (clientHead != null || requestBranchId != null) {
                throw new IllegalStateException(CONFLICT_MESSAGE);
            }
            erdId = UUID.randomUUID().toString();
            if (erdDao.insertErd(query.set("erdId", erdId)) == 0) {
                throw new IllegalArgumentException("프로젝트가 존재하지 않습니다.");
            }
            branch = createMainBranch(erdId);
            erd = erdDao.selectErdByProject(query);
        } else {
            // 같은 ERD 의 저장은 한 줄로 : 행을 잠근 뒤 다시 읽어서 최신 상태에서 확인한다
            erdId = String.valueOf(erd.get("erdId"));
            erdDao.lockErd(new BaseMap().set("erdId", erdId));
            erd = erdDao.selectErdByProject(query);
            branch = resolveBranch(erd, requestBranchId);
        }

        // 불러온 뒤 다른 사람이 이 브랜치에 먼저 저장했으면 저장하지 않는다
        String actualHead = text(branch.get("headCommitId"));
        if (!Objects.equals(clientHead, actualHead)) {
            throw new IllegalStateException(CONFLICT_MESSAGE);
        }

        // main 에는 표준에 없는 컬럼이 들어갈 수 없다 (브랜치에는 저장할 수 있다). 첫 저장(main 생성)도 같다
        if (isMain(branch)) {
            erdStandard.requireCompliant(projectId, tables, "저장");
        }

        Rows data = buildRows(subjects, tables, relations);

        // main 브랜치는 현재 내용을 T_ERD_TABLE 등에 그대로 둔다 : 하위 데이터를 지우고 다시 넣는다
        if (isMain(branch)) {
            replaceMainContent(erdId, ((Number) erd.get("version")).intValue(), dbmsCd, data);
        }

        String memo = text(body.get("memo"));
        if (memo != null && memo.length() > MEMO_MAX_LENGTH) {
            memo = memo.substring(0, MEMO_MAX_LENGTH);
        }

        // 머지 커밋이면 합쳐 들어온 쪽 커밋을 두 번째 부모로 남긴다
        String mergeParentId = text(body.get("mergeParentId"));
        if (mergeParentId != null
                && (mergeParentId.equals(actualHead)
                || erdDao.selectErdCommit(new BaseMap().set("erdId", erdId).set("historyId", mergeParentId)) == null)) {
            throw new IllegalArgumentException("합친 커밋 정보가 올바르지 않습니다.");
        }

        String branchId = String.valueOf(branch.get("branchId"));
        String commitId = insertCommit(erdId, branchId, actualHead, mergeParentId, memo, toGraph(data, dbmsCd));
        erdDao.updateErdBranchHead(new BaseMap().set("branchId", branchId).set("headCommitId", commitId));

        return new BaseMap()
                .set("erdId", erdId)
                .set("branchId", branchId)
                .set("branchNm", branch.get("branchNm"))
                .set("mainYn", branch.get("mainYn"))
                .set("headCommitId", commitId);
    }

    // main 브랜치의 현재 내용(T_ERD_TABLE 등)을 통째로 바꾼다 : 하위 데이터를 지우고 다시 넣는다
    private void replaceMainContent(String erdId, int currentVersion, String dbmsCd, Rows data) {
        if (erdDao.updateErd(updateQuery(new BaseMap().set("erdId", erdId).set("dbmsCd", dbmsCd).set("version", currentVersion))) == 0) {
            throw new IllegalStateException(CONFLICT_MESSAGE);
        }

        // 테이블을 지우면 컬럼/관계는 CASCADE 로 함께 지워진다. 테이블이 참조하는 주제 영역이므로 테이블을 먼저 지운다
        BaseMap erdKey = new BaseMap().set("erdId", erdId);
        erdDao.deleteErdTables(erdKey);
        erdDao.deleteErdSubjects(erdKey);

        // 부모(FK 참조) 순서대로 : 주제 영역 → 테이블 → 컬럼 → 관계 → 관계 컬럼
        insertChunks(data.subjects(), erdId, erdDao::insertErdSubjects);
        insertChunks(data.tables(), erdId, erdDao::insertErdTables);
        insertChunks(data.columns(), erdId, erdDao::insertErdColumns);
        insertChunks(data.relations(), erdId, erdDao::insertErdRelations);
        insertChunks(data.relationColumns(), erdId, erdDao::insertErdRelationColumns);
    }

    // ───────── 브랜치 / 커밋 도우미 ─────────
    private boolean isMain(BaseMap branch) {
        return "Y".equals(branch.get("mainYn"));
    }

    // branchId 가 없으면 main, 있으면 이 ERD 의 그 브랜치
    private BaseMap resolveBranch(BaseMap erd, String branchId) {
        BaseMap main = ensureMainBranch(erd);
        if (branchId == null) {
            return main;
        }
        BaseMap branch = erdDao.selectErdBranch(new BaseMap().set("erdId", erd.get("erdId")).set("branchId", branchId));
        if (branch == null) {
            throw new IllegalArgumentException("브랜치를 찾을 수 없습니다. 삭제되었을 수 있습니다.");
        }
        return branch;
    }

    private BaseMap createMainBranch(String erdId) {
        erdDao.insertErdBranch(updateQuery(new BaseMap()
                .set("branchId", UUID.randomUUID().toString())
                .set("erdId", erdId)
                .set("branchNm", MAIN_BRANCH_NM)
                .set("headCommitId", null)
                .set("mainYn", "Y")));
        return erdDao.selectErdMainBranch(new BaseMap().set("erdId", erdId));
    }

    // main 브랜치가 없는 ERD (브랜치 기능 이전에 저장한 것) : main 브랜치를 만들고, 쌓여 있던 이력을 일직선 커밋으로 잇는다.
    //   이력이 하나도 없으면 지금 내용으로 첫 커밋을 만든다
    private BaseMap ensureMainBranch(BaseMap erd) {
        String erdId = String.valueOf(erd.get("erdId"));
        BaseMap main = erdDao.selectErdMainBranch(new BaseMap().set("erdId", erdId));
        if (main != null) {
            return main;
        }

        erdDao.lockErd(new BaseMap().set("erdId", erdId));
        main = erdDao.selectErdMainBranch(new BaseMap().set("erdId", erdId));   // 기다리는 동안 다른 요청이 만들었을 수 있다
        if (main != null) {
            return main;
        }

        main = createMainBranch(erdId);
        String branchId = String.valueOf(main.get("branchId"));
        erdDao.linkLegacyHistory(new BaseMap().set("erdId", erdId).set("branchId", branchId));

        BaseMap last = erdDao.selectLastErdHistory(new BaseMap().set("erdId", erdId));
        String head = last != null
                ? String.valueOf(last.get("historyId"))
                : insertCommit(erdId, branchId, null, null, "초기 상태",
                        loadGraph(erdId).set("dbmsCd", erd.get("dbmsCd")));

        erdDao.updateErdBranchHead(new BaseMap().set("branchId", branchId).set("headCommitId", head));
        return erdDao.selectErdMainBranch(new BaseMap().set("erdId", erdId));
    }

    // 커밋 한 개를 남기고 그 id 를 돌려준다. graph = { dbmsCd, subjects, tables, relations }
    private String insertCommit(String erdId, String branchId, String parentId, String mergeParentId, String memo, BaseMap graph) {
        String snapshot;
        try {
            snapshot = objectMapper.writeValueAsString(graph);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장 이력을 만들 수 없습니다.", e);
        }

        int commitNo = ((Number) erdDao.selectNextErdCommitNo(new BaseMap().set("erdId", erdId)).get("commitNo")).intValue();
        String historyId = UUID.randomUUID().toString();
        erdDao.insertErdHistory(updateQuery(new BaseMap()
                .set("historyId", historyId)
                .set("erdId", erdId)
                .set("parentId", parentId)
                .set("mergeParentId", mergeParentId)
                .set("branchId", branchId)
                .set("commitNo", commitNo)
                .set("memo", memo)
                .set("subjectCnt", ((List<?>) graph.get("subjects")).size())
                .set("tableCnt", ((List<?>) graph.get("tables")).size())
                .set("relationCnt", ((List<?>) graph.get("relations")).size())
                .set("snapshot", snapshot)));
        return historyId;
    }

    private Map<String, Object> readSnapshot(String erdId, String historyId) {
        BaseMap history = historyId == null
                ? null
                : erdDao.selectErdHistory(new BaseMap().set("erdId", erdId).set("historyId", historyId));
        if (history == null) {
            throw new IllegalStateException("저장 이력을 찾을 수 없습니다.");
        }
        try {
            return objectMapper.readValue(String.valueOf(history.get("snapshot")), new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("저장 이력을 읽을 수 없습니다.", e);
        }
    }

    // 저장한 행들을 화면이 불러오는 형식(테이블 안에 컬럼, 관계 안에 관계 컬럼)으로 다시 묶는다 → 커밋 스냅샷
    private BaseMap toGraph(Rows data, String dbmsCd) {
        Map<Object, List<BaseMap>> columnsByTable = groupBy(data.columns(), "tableId");
        Map<Object, List<BaseMap>> columnsByRelation = groupBy(data.relationColumns(), "relId");
        data.tables().forEach((table) -> table.set("columns", columnsByTable.getOrDefault(table.get("tableId"), new ArrayList<>())));
        data.relations().forEach((relation) -> relation.set("columns", columnsByRelation.getOrDefault(relation.get("relId"), new ArrayList<>())));

        return new BaseMap()
                .set("dbmsCd", dbmsCd)
                .set("subjects", data.subjects())
                .set("tables", data.tables())
                .set("relations", data.relations());
    }

    // ───────── 저장할 행 만들기 ─────────
    private Rows buildRows(List<Map<String, Object>> subjects, List<Map<String, Object>> tables, List<Map<String, Object>> relations) {
        List<BaseMap> subjectRows = new ArrayList<>();
        for (Map<String, Object> subject : subjects) {
            subjectRows.add(new BaseMap()
                    .set("subjectId", text(subject.get("subjectId")))
                    .set("subjectNm", text(subject.get("subjectNm")))
                    .set("color", text(subject.get("color")))
                    .set("posX", number(subject.get("posX")))
                    .set("posY", number(subject.get("posY")))
                    .set("width", number(subject.get("width")))
                    .set("height", number(subject.get("height"))));
        }

        List<BaseMap> tableRows = new ArrayList<>();
        List<BaseMap> columnRows = new ArrayList<>();
        for (Map<String, Object> table : tables) {
            String tableId = text(table.get("tableId"));
            tableRows.add(new BaseMap()
                    .set("tableId", tableId)
                    .set("subjectId", text(table.get("subjectId")))
                    .set("tableNm", text(table.get("tableNm")))
                    .set("tableLgcNm", text(table.get("tableLgcNm")))
                    .set("tableDc", text(table.get("tableDc")))
                    .set("posX", number(table.get("posX")))
                    .set("posY", number(table.get("posY"))));

            int order = 0;
            for (Map<String, Object> column : rows(table.get("columns"))) {
                order += 1;
                columnRows.add(new BaseMap()
                        .set("columnId", text(column.get("columnId")))
                        .set("tableId", tableId)
                        .set("columnNm", text(column.get("columnNm")))
                        .set("columnLgcNm", text(column.get("columnLgcNm")))
                        .set("columnDc", text(column.get("columnDc")))
                        .set("dataType", text(column.get("dataType")))
                        .set("dataLen", text(column.get("dataLen")))
                        .set("pkYn", yn(column.get("pkYn")))
                        .set("nnYn", yn(column.get("pkYn")).equals("Y") ? "Y" : yn(column.get("nnYn")))   // PK 는 항상 NOT NULL
                        .set("uqYn", yn(column.get("uqYn")))
                        .set("aiYn", yn(column.get("aiYn")))
                        .set("fkYn", yn(column.get("fkYn")))
                        .set("defaultVal", text(column.get("defaultVal")))
                        .set("columnOrd", order));
            }
        }

        List<BaseMap> relationRows = new ArrayList<>();
        List<BaseMap> relationColumnRows = new ArrayList<>();
        for (Map<String, Object> relation : relations) {
            String relId = text(relation.get("relId"));
            relationRows.add(new BaseMap()
                    .set("relId", relId)
                    .set("parentTableId", text(relation.get("parentTableId")))
                    .set("childTableId", text(relation.get("childTableId")))
                    .set("sourceHandle", text(relation.get("sourceHandle")))
                    .set("targetHandle", text(relation.get("targetHandle")))
                    .set("identifyingYn", yn(relation.get("identifyingYn")))
                    .set("cardinalityCd", text(relation.get("cardinalityCd")) == null ? "1:N" : text(relation.get("cardinalityCd")))
                    .set("parentOptionalYn", yn(relation.get("parentOptionalYn"))));

            int order = 0;
            for (Map<String, Object> column : rows(relation.get("columns"))) {
                order += 1;
                relationColumnRows.add(new BaseMap()
                        .set("relId", relId)
                        .set("parentColumnId", text(column.get("parentColumnId")))
                        .set("childColumnId", text(column.get("childColumnId")))
                        .set("columnOrd", order));
            }
        }

        return new Rows(subjectRows, tableRows, columnRows, relationRows, relationColumnRows);
    }

    // ───────── 검증 ─────────
    private void validate(List<Map<String, Object>> subjects, List<Map<String, Object>> tables, List<Map<String, Object>> relations) {
        Set<String> subjectIds = new HashSet<>();
        for (Map<String, Object> subject : subjects) {
            String subjectId = text(subject.get("subjectId"));
            if (subjectId == null || !subjectIds.add(subjectId)) {
                throw new IllegalArgumentException("주제 영역 정보가 올바르지 않습니다.");
            }
            if (text(subject.get("subjectNm")) == null) {
                throw new IllegalArgumentException("주제 영역 이름을 입력해 주세요.");
            }
        }

        Set<String> tableNames = new HashSet<>();
        Map<String, Set<String>> columnIdsByTable = new HashMap<>();
        Set<String> tableIds = new HashSet<>();

        for (Map<String, Object> table : tables) {
            String tableId = text(table.get("tableId"));
            String tableNm = text(table.get("tableNm"));
            String tableSubjectId = text(table.get("subjectId"));
            if (tableSubjectId != null && !subjectIds.contains(tableSubjectId)) {
                throw new IllegalArgumentException("테이블의 주제 영역 정보가 올바르지 않습니다.");
            }
            if (tableId == null || !tableIds.add(tableId)) {
                throw new IllegalArgumentException("테이블 정보가 올바르지 않습니다.");
            }
            if (tableNm == null) {
                throw new IllegalArgumentException("테이블 물리명을 입력해 주세요.");
            }
            if (!tableNames.add(tableNm.toLowerCase())) {
                throw new IllegalArgumentException("테이블 이름이 중복되었습니다. (" + tableNm + ")");
            }

            Set<String> columnNames = new HashSet<>();
            Set<String> columnIds = new HashSet<>();
            for (Map<String, Object> column : rows(table.get("columns"))) {
                String columnId = text(column.get("columnId"));
                String columnNm = text(column.get("columnNm"));
                if (columnId == null || !columnIds.add(columnId)) {
                    throw new IllegalArgumentException("컬럼 정보가 올바르지 않습니다. (" + tableNm + ")");
                }
                if (columnNm == null) {
                    throw new IllegalArgumentException("컬럼 물리명을 입력해 주세요. (" + tableNm + ")");
                }
                String dataType = text(column.get("dataType"));
                if (dataType == null) {
                    throw new IllegalArgumentException("컬럼 타입을 입력해 주세요. (" + tableNm + "." + columnNm + ")");
                }
                // 타입 · 길이는 DDL · 이관 SQL 에 그대로 들어가므로 정해진 모양만 받는다 (보안 점검 M5, 화면 generate.js 와 같은 규칙)
                if (dataType.length() > 50 || !DATA_TYPE.matcher(dataType).matches()) {
                    throw new IllegalArgumentException("컬럼 타입은 영문 · 숫자 · 공백과 (길이) 만 쓸 수 있습니다. (" + tableNm + "." + columnNm + ")");
                }
                String dataLen = text(column.get("dataLen"));
                if (dataLen != null && !DATA_LEN.matcher(dataLen).matches()) {
                    throw new IllegalArgumentException("컬럼 길이는 숫자 또는 '숫자,숫자' 로 입력해 주세요. (" + tableNm + "." + columnNm + ")");
                }
                if (!columnNames.add(columnNm.toLowerCase())) {
                    throw new IllegalArgumentException("컬럼 이름이 중복되었습니다. (" + tableNm + "." + columnNm + ")");
                }
            }
            columnIdsByTable.put(tableId, columnIds);
        }

        for (Map<String, Object> relation : relations) {
            String parentId = text(relation.get("parentTableId"));
            String childId = text(relation.get("childTableId"));
            if (text(relation.get("relId")) == null || !tableIds.contains(parentId) || !tableIds.contains(childId)) {
                throw new IllegalArgumentException("관계 정보가 올바르지 않습니다.");
            }
            for (Map<String, Object> column : rows(relation.get("columns"))) {
                // 부모 컬럼은 부모 테이블 소속, 자식 컬럼은 자식 테이블 소속이어야 한다
                if (!columnIdsByTable.get(parentId).contains(text(column.get("parentColumnId")))
                        || !columnIdsByTable.get(childId).contains(text(column.get("childColumnId")))) {
                    throw new IllegalArgumentException("관계의 컬럼 정보가 올바르지 않습니다.");
                }
            }
        }
    }

    // ───────── 도우미 ─────────
    private void insertChunks(List<BaseMap> rows, String erdId, java.util.function.ToIntFunction<BaseMap> insert) {
        for (int from = 0; from < rows.size(); from += INSERT_CHUNK) {
            List<BaseMap> chunk = rows.subList(from, Math.min(from + INSERT_CHUNK, rows.size()));
            insert.applyAsInt(new BaseMap().set("erdId", erdId).set("rows", chunk));
        }
    }

    private Map<Object, List<BaseMap>> groupBy(List<BaseMap> list, String key) {
        Map<Object, List<BaseMap>> result = new LinkedHashMap<>();
        for (BaseMap row : list) {
            result.computeIfAbsent(row.get(key), (k) -> new ArrayList<>()).add(row);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(Object value) {
        return value instanceof List<?> list ? (List<Map<String, Object>>) list : new ArrayList<>();
    }

    private String text(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        return value.toString().trim();
    }

    private String yn(Object value) {
        return "Y".equals(value) ? "Y" : "N";
    }

    private double number(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0;
    }
}
