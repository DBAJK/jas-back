package jas.jasback.domain.erd.service;

import jas.jasback.com.BaseMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 실제 DB(application.yml 의 PostgreSQL) 로 ERD 브랜치 / 머지 흐름을 확인하는 통합 테스트.
 *
 * 테스트마다 전용 프로젝트를 만들어 쓰고, 테스트가 끝나면 트랜잭션을 롤백하므로 DB 에는 아무것도 남지 않는다.
 */
@SpringBootTest
@Transactional
class ErdMergeFlowTest {

    @Autowired
    private ErdService erdService;

    @Autowired
    private JdbcTemplate jdbc;

    private int projectId;

    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("loginUserId", "itest");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        List<String> statuses = jdbc.queryForList("SELECT STATUS_CD FROM T_PROJECT WHERE STATUS_CD IS NOT NULL LIMIT 1", String.class);
        projectId = jdbc.queryForObject("""
                INSERT INTO T_PROJECT (PROJECT_ID, PROJECT_NM, PROJECT_DC, STATUS_CD, DEL_YN, CRT_DT, CREATR_ID, MDFCN_DT, MDFR_ID)
                VALUES (NEXTVAL('SEQ_PROJECT'), ?, 'ERD 머지 통합 테스트', ?, 'N', CURRENT_DATE, 'itest', CURRENT_DATE, 'itest')
                RETURNING PROJECT_ID
                """, Integer.class, "ITEST-" + System.nanoTime(), statuses.isEmpty() ? "A" : statuses.get(0));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    // ───────── 입력 만들기 ─────────
    private static String id() {
        return UUID.randomUUID().toString();
    }

    private static Map<String, Object> col(String id, String name) {
        Map<String, Object> column = new LinkedHashMap<>();
        column.put("columnId", id);
        column.put("columnNm", name);
        column.put("columnLgcNm", "");
        column.put("dataType", "VARCHAR");
        column.put("dataLen", "50");
        column.put("pkYn", "N");
        column.put("nnYn", "N");
        column.put("uqYn", "N");
        column.put("aiYn", "N");
        column.put("fkYn", "N");
        column.put("defaultVal", "");
        return column;
    }

    @SafeVarargs
    private static Map<String, Object> table(String id, String name, double x, Map<String, Object>... columns) {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("tableId", id);
        table.put("tableNm", name);
        table.put("tableLgcNm", "");
        table.put("posX", x);
        table.put("posY", 0);
        table.put("columns", new ArrayList<>(List.of(columns)));
        return table;
    }

    private static Map<String, Object> relation(String id, String parent, String child, String parentCol, String childCol) {
        Map<String, Object> relation = new LinkedHashMap<>();
        relation.put("relId", id);
        relation.put("parentTableId", parent);
        relation.put("childTableId", child);
        relation.put("sourceHandle", "r");
        relation.put("targetHandle", "l");
        relation.put("identifyingYn", "N");
        relation.put("cardinalityCd", "1:N");
        relation.put("parentOptionalYn", "N");
        relation.put("columns", new ArrayList<>(List.of(Map.of("parentColumnId", parentCol, "childColumnId", childCol))));
        return relation;
    }

    @SafeVarargs
    private static List<Map<String, Object>> list(Map<String, Object>... items) {
        return new ArrayList<>(List.of(items));
    }

    // ───────── 서비스 호출 ─────────
    private BaseMap save(String branchId, String head, String memo, String mergeParentId,
                         List<Map<String, Object>> tables, List<Map<String, Object>> relations) {
        return erdService.saveErd(new BaseMap()
                .set("projectId", projectId).set("dbmsCd", "POSTGRESQL")
                .set("branchId", branchId).set("headCommitId", head)
                .set("memo", memo).set("mergeParentId", mergeParentId)
                .set("subjects", new ArrayList<>()).set("tables", tables).set("relations", relations));
    }

    private BaseMap branch(String name, String commitId) {
        return erdService.createBranch(new BaseMap().set("projectId", projectId).set("branchNm", name).set("commitId", commitId));
    }

    private BaseMap merge(BaseMap target, String sourceCommitId, Map<String, Object> resolutions) {
        return erdService.mergeErd(new BaseMap()
                .set("projectId", projectId).set("branchId", target.get("branchId")).set("headCommitId", target.get("headCommitId"))
                .set("sourceCommitId", sourceCommitId).set("resolutions", resolutions));
    }

    private BaseMap forward(BaseMap target, String sourceCommitId) {
        return erdService.forwardBranch(new BaseMap()
                .set("projectId", projectId).set("branchId", target.get("branchId")).set("headCommitId", target.get("headCommitId"))
                .set("sourceCommitId", sourceCommitId));
    }

    private BaseMap loadMain() {
        return erdService.getErd(new BaseMap().set("projectId", projectId));
    }

    private BaseMap load(Object branchId) {
        return erdService.getErd(new BaseMap().set("projectId", projectId).set("branchId", branchId));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> tablesOf(Map<String, Object> graph) {
        return (List<Map<String, Object>>) graph.get("tables");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> columnsOf(Map<String, Object> table) {
        return (List<Map<String, Object>>) table.get("columns");
    }

    private static Set<String> tableNames(Map<String, Object> graph) {
        return tablesOf(graph).stream().map((t) -> String.valueOf(t.get("tableNm"))).collect(Collectors.toSet());
    }

    private static Map<String, Object> tableNamed(Map<String, Object> graph, String name) {
        return tablesOf(graph).stream().filter((t) -> name.equals(t.get("tableNm"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> commits() {
        return (List<Map<String, Object>>) erdService.getErdGraph(new BaseMap().set("projectId", projectId)).get("commits");
    }

    // ───────── fast-forward ─────────
    @SuppressWarnings("unchecked")
    @Test
    void fast_forward_는_새_커밋_없이_main_의_끝과_내용을_옮긴다() {
        String t1 = id(), t2 = id(), t3 = id(), c1 = id(), c2 = id(), d1 = id(), d2 = id(), e1 = id();
        var base = save(null, null, "기준", null,
                list(table(t1, "T1", 0, col(c1, "ID"), col(c2, "NAME")), table(t2, "T2", 300, col(d1, "ID"), col(d2, "T1_ID"))),
                list(relation(id(), t1, t2, c1, d2)));

        var a = branch("a", String.valueOf(base.get("headCommitId")));
        var aSaved = save(String.valueOf(a.get("branchId")), String.valueOf(a.get("headCommitId")), "a 작업", null,
                list(table(t1, "T1", 0, col(c1, "ID"), col(c2, "NAME")), table(t2, "T2", 300, col(d1, "ID"), col(d2, "T1_ID")),
                        table(t3, "T3", 600, col(e1, "ID"))),
                list(relation(id(), t1, t2, c1, d2)));

        // 현재 main 은 a 의 조상 → fast-forward
        var result = merge(base, String.valueOf(aSaved.get("headCommitId")), Map.of());
        assertEquals(Boolean.TRUE, result.get("fastForward"));
        assertEquals(2, commits().size());

        var moved = forward(base, String.valueOf(aSaved.get("headCommitId")));
        assertEquals(aSaved.get("headCommitId"), moved.get("headCommitId"));
        assertEquals(2, commits().size());   // 새 커밋 없음

        // main 의 실제 내용(T_ERD_TABLE 등)이 a 의 내용으로 바뀌었다
        var main = loadMain();
        assertEquals(Set.of("T1", "T2", "T3"), tableNames(main));
        assertEquals(2, columnsOf(tableNamed(main, "T1")).size());
        assertEquals(1, ((List<?>) main.get("relations")).size());
        assertEquals(1, ((List<?>) ((Map<String, Object>) ((List<?>) main.get("relations")).get(0)).get("columns")).size());

        // 옮긴 뒤에도 평소처럼 저장된다
        var next = save(String.valueOf(moved.get("branchId")), String.valueOf(moved.get("headCommitId")), "main 작업", null,
                list(table(t1, "T1", 0, col(c1, "ID"), col(c2, "NAME")), table(t2, "T2", 300, col(d1, "ID"), col(d2, "T1_ID")),
                        table(t3, "T3", 600, col(e1, "ID")), table(id(), "T4", 900, col(id(), "ID"))),
                list(relation(id(), t1, t2, c1, d2)));
        assertEquals(3, commits().size());
        assertEquals(4, tablesOf(loadMain()).size());

        // 이미 옮겨진 뒤의 오래된 끝 커밋으로는 다시 옮길 수 없다
        assertThrows(IllegalStateException.class, () -> forward(base, String.valueOf(aSaved.get("headCommitId"))));
        assertNotNull(next.get("headCommitId"));
    }

    // ───────── 충돌 없는 머지 ─────────
    @Test
    void 갈라진_두_브랜치는_충돌이_없으면_머지_커밋으로_합쳐진다() {
        String t1 = id(), t3 = id(), t4 = id(), c1 = id();
        var base = save(null, null, "기준", null, list(table(t1, "T1", 0, col(c1, "ID"))), list());

        var a = branch("a", String.valueOf(base.get("headCommitId")));
        var aSaved = save(String.valueOf(a.get("branchId")), String.valueOf(a.get("headCommitId")), "a: T3 추가", null,
                list(table(t1, "T1", 0, col(c1, "ID")), table(t3, "T3", 300, col(id(), "ID"))), list());
        var mainSaved = save(null, String.valueOf(base.get("headCommitId")), "main: T4 추가", null,
                list(table(t1, "T1", 0, col(c1, "ID")), table(t4, "T4", 600, col(id(), "ID"))), list());

        var result = merge(mainSaved, String.valueOf(aSaved.get("headCommitId")), Map.of());
        assertNull(result.get("fastForward"));
        assertEquals(Boolean.FALSE, result.get("alreadyMerged"));
        assertTrue(((List<?>) result.get("conflicts")).isEmpty());

        @SuppressWarnings("unchecked")
        var snapshot = (Map<String, Object>) result.get("snapshot");
        assertEquals(Set.of("T1", "T3", "T4"), tableNames(snapshot));

        // 화면이 결과를 올려 놓고 저장하면 머지 커밋(부모 둘)이 된다
        var mergedSave = save(null, String.valueOf(mainSaved.get("headCommitId")), "'a' 머지", String.valueOf(aSaved.get("headCommitId")),
                tablesOf(snapshot), list());
        var merged = commits().stream().filter((c) -> mergedSave.get("headCommitId").equals(c.get("historyId"))).findFirst().orElseThrow();
        assertEquals(mainSaved.get("headCommitId"), merged.get("parentId"));
        assertEquals(aSaved.get("headCommitId"), merged.get("mergeParentId"));
        assertEquals(Set.of("T1", "T3", "T4"), tableNames(loadMain()));

        // 두 커밋 비교 : 기준 → a 에서는 T3 추가, a → 머지 커밋에서는 T4 추가
        @SuppressWarnings("unchecked")
        var compared = (List<Map<String, Object>>) erdService.compareErd(new BaseMap().set("projectId", projectId)
                .set("fromId", base.get("headCommitId")).set("toId", aSaved.get("headCommitId"))).get("changes");
        assertEquals(1, compared.size());
        assertEquals("T3", compared.get(0).get("name"));
        assertEquals("ADD", compared.get(0).get("state"));

        // a 브랜치는 그대로이고, 다시 머지하면 이미 합쳐졌다고 나온다
        assertEquals(Set.of("T1", "T3"), tableNames(load(a.get("branchId"))));
        assertEquals(Boolean.TRUE, merge(mergedSave, String.valueOf(aSaved.get("headCommitId")), Map.of()).get("alreadyMerged"));
    }

    // ───────── 충돌 + 직접 합친 결과 ─────────
    @SuppressWarnings("unchecked")
    @Test
    void 충돌은_컬럼을_골라_합친_결과로_풀어서_저장할_수_있다() {
        String t1 = id(), c1 = id(), c2 = id();
        var base = save(null, null, "기준", null, list(table(t1, "T1", 0, col(c1, "ID"), col(c2, "NAME"))), list());

        var a = branch("a", String.valueOf(base.get("headCommitId")));
        var aSaved = save(String.valueOf(a.get("branchId")), String.valueOf(a.get("headCommitId")), "a: ID 이름 변경", null,
                list(table(t1, "T1", 0, col(c1, "ID_A"), col(c2, "NAME"))), list());
        var mainSaved = save(null, String.valueOf(base.get("headCommitId")), "main: NAME 이름 변경", null,
                list(table(t1, "T1", 0, col(c1, "ID"), col(c2, "NAME_MAIN"))), list());

        // 같은 테이블을 다르게 고쳤으니 테이블 단위 충돌이고, 화면이 쓸 양쪽 내용이 함께 온다
        var result = merge(mainSaved, String.valueOf(aSaved.get("headCommitId")), Map.of());
        var conflicts = (List<Map<String, Object>>) result.get("conflicts");
        assertEquals(1, conflicts.size());
        assertNull(result.get("snapshot"));
        var conflict = conflicts.get(0);
        assertEquals("TABLE", conflict.get("kind"));
        assertNotNull(conflict.get("oursView"));
        assertNotNull(conflict.get("theirsView"));
        var oursData = (Map<String, Object>) conflict.get("oursData");
        var theirsData = (Map<String, Object>) conflict.get("theirsData");

        // 컬럼마다 어느 쪽에서 가져올지 고른 결과 : ID 는 a 쪽(ID_A), NAME 은 main 쪽(NAME_MAIN)
        var custom = new LinkedHashMap<>(oursData);
        custom.put("columns", new ArrayList<>(List.of(columnsOf(theirsData).get(0), columnsOf(oursData).get(1))));

        var resolved = merge(mainSaved, String.valueOf(aSaved.get("headCommitId")), Map.of(t1, custom));
        assertTrue(((List<?>) resolved.get("conflicts")).isEmpty());
        var snapshot = (Map<String, Object>) resolved.get("snapshot");
        var columns = columnsOf(tablesOf(snapshot).get(0));
        assertEquals("ID_A", columns.get(0).get("columnNm"));
        assertEquals("NAME_MAIN", columns.get(1).get("columnNm"));

        // 한쪽 그대로를 고르는 방식도 그대로 된다
        var keepTheirs = merge(mainSaved, String.valueOf(aSaved.get("headCommitId")), Map.of(t1, "THEIRS"));
        assertEquals("ID_A", columnsOf(tablesOf((Map<String, Object>) keepTheirs.get("snapshot")).get(0)).get(0).get("columnNm"));
        assertTrue(((List<?>) keepTheirs.get("conflicts")).isEmpty());

        // 반영한 결과를 저장하면 머지 커밋이 되고 main 의 실제 내용이 된다
        save(null, String.valueOf(mainSaved.get("headCommitId")), "'a' 머지", String.valueOf(aSaved.get("headCommitId")),
                tablesOf(snapshot), list());
        var main = loadMain();
        assertEquals(1, tablesOf(main).size());
        assertEquals(List.of("ID_A", "NAME_MAIN"),
                columnsOf(tablesOf(main).get(0)).stream().map((c) -> String.valueOf(c.get("columnNm"))).toList());
    }
}
