package jas.jasback.domain.erd.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// DB 없이 머지 규칙만 확인한다 (화면이 주고받는 스냅샷 형식 그대로의 Map 으로)
class ErdMergerTest {

    private static Map<String, Object> col(String id, String name) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("columnId", id);
        c.put("columnNm", name);
        c.put("dataType", "VARCHAR");
        c.put("dataLen", "100");
        c.put("pkYn", "N");
        c.put("nnYn", "N");
        c.put("uqYn", "N");
        c.put("aiYn", "N");
        c.put("fkYn", "N");
        return c;
    }

    private static Map<String, Object> table(String id, String name, double x, double y, Map<String, Object>... columns) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("tableId", id);
        t.put("tableNm", name);
        t.put("posX", x);
        t.put("posY", y);
        t.put("columns", new ArrayList<>(List.of(columns)));
        return t;
    }

    private static Map<String, Object> relation(String id, String parent, String child, String parentCol, String childCol, String card) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("relId", id);
        r.put("parentTableId", parent);
        r.put("childTableId", child);
        r.put("sourceHandle", "r");
        r.put("targetHandle", "l");
        r.put("cardinalityCd", card);
        r.put("identifyingYn", "N");
        r.put("parentOptionalYn", "N");
        r.put("columns", new ArrayList<>(List.of(Map.of("parentColumnId", parentCol, "childColumnId", childCol))));
        return r;
    }

    @SafeVarargs
    private static Map<String, Object> graph(List<Map<String, Object>> relations, Map<String, Object>... tables) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("dbmsCd", "POSTGRESQL");
        g.put("subjects", new ArrayList<>());
        g.put("tables", new ArrayList<>(List.of(tables)));
        g.put("relations", relations);
        return g;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> tables(ErdMerger.Result result) {
        return (List<Map<String, Object>>) result.snapshot().get("tables");
    }

    private static Map<String, Object> byId(List<Map<String, Object>> rows, String key, String id) {
        return rows.stream().filter((r) -> id.equals(r.get(key))).findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    @Test
    void 한쪽에서만_추가한_테이블은_그대로_합쳐진다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")), table("t2", "B", 100, 0, col("c2", "ID")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals(2, tables(result).size());
        assertNotNull(byId(tables(result), "tableId", "t2"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 양쪽이_같은_테이블의_다른_컬럼을_바꾸면_테이블_단위_충돌이다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID"), col("c2", "NAME")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID_OURS"), col("c2", "NAME")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID"), col("c2", "NAME_THEIRS")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertEquals(1, result.conflicts().size());
        assertEquals("TABLE", result.conflicts().get(0).get("kind"));
        assertEquals("t1", result.conflicts().get(0).get("id"));
        assertEquals("MODIFY", result.conflicts().get(0).get("ours"));
        assertNull(result.snapshot());   // 풀리지 않은 충돌이 있으면 결과를 만들지 않는다

        // 충돌 화면이 나란히 비교할 내용 : 컬럼은 columnId 를 key 로, 한 줄 요약을 text 로 준다
        var oursView = (Map<String, Object>) result.conflicts().get(0).get("oursView");
        var oursItems = (List<Map<String, Object>>) oursView.get("items");
        assertEquals("c1", oursItems.get(0).get("key"));
        assertTrue(String.valueOf(oursItems.get(0).get("text")).startsWith("ID_OURS"));
        assertNotNull(result.conflicts().get(0).get("baseView"));
        assertNotNull(result.conflicts().get(0).get("theirsView"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 충돌은_화면에서_컬럼을_골라_합친_테이블로도_풀_수_있다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 10, 20, col("c1", "ID"), col("c2", "NAME")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 10, 20, col("c1", "ID_OURS"), col("c2", "NAME")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 10, 20, col("c1", "ID"), col("c2", "NAME_THEIRS")));

        // 서버가 내려 준 양쪽 테이블 원본을 화면이 컬럼 단위로 골라 합친 결과
        var conflict = ErdMerger.merge(base, ours, theirs, Map.of()).conflicts().get(0);
        var oursData = (Map<String, Object>) conflict.get("oursData");
        var theirsData = (Map<String, Object>) conflict.get("theirsData");
        var custom = new LinkedHashMap<String, Object>(oursData);
        custom.put("columns", List.of(((List<Map<String, Object>>) oursData.get("columns")).get(0),
                ((List<Map<String, Object>>) theirsData.get("columns")).get(1)));

        var result = ErdMerger.merge(base, ours, theirs, Map.of("t1", custom));

        assertTrue(result.conflicts().isEmpty());
        var columns = (List<Map<String, Object>>) tables(result).get(0).get("columns");
        assertEquals("ID_OURS", columns.get(0).get("columnNm"));
        assertEquals("NAME_THEIRS", columns.get(1).get("columnNm"));

        // 컬럼 id 가 겹치면 올바르지 않은 결과이므로 받지 않는다
        var broken = new LinkedHashMap<String, Object>(oursData);
        broken.put("columns", List.of(col("c1", "A"), col("c1", "B")));
        assertThrows(IllegalArgumentException.class, () -> ErdMerger.merge(base, ours, theirs, Map.of("t1", broken)));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 충돌은_테이블_단위로_우리쪽_상대쪽을_고르면_풀린다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID_OURS")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID_THEIRS")));

        var pickTheirs = ErdMerger.merge(base, ours, theirs, Map.of("t1", "THEIRS"));
        var pickOurs = ErdMerger.merge(base, ours, theirs, Map.of("t1", "OURS"));

        assertTrue(pickTheirs.conflicts().isEmpty());
        assertEquals("ID_THEIRS", ((List<Map<String, Object>>) tables(pickTheirs).get(0).get("columns")).get(0).get("columnNm"));
        assertEquals("ID_OURS", ((List<Map<String, Object>>) tables(pickOurs).get(0).get("columns")).get(0).get("columnNm"));
    }

    @Test
    void 위치만_바꾼_쪽과_이름을_바꾼_쪽은_충돌없이_둘_다_반영된다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 500, 300, col("c1", "ID")));      // 위치만
        var theirs = graph(new ArrayList<>(), table("t1", "A_RENAMED", 0, 0, col("c1", "ID")));  // 이름만

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals("A_RENAMED", tables(result).get(0).get("tableNm"));
        assertEquals(500.0, tables(result).get(0).get("posX"));
        assertEquals(300.0, tables(result).get(0).get("posY"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 양쪽이_위치를_다르게_옮겨도_충돌이_아니고_우리쪽을_따른다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 500, 0, col("c1", "ID")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 900, col("c1", "ID")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals(500.0, tables(result).get(0).get("posX"));
        assertEquals(0.0, tables(result).get(0).get("posY"));

        // 양쪽이 다르게 옮긴 테이블은 화면이 고르도록 두 위치를 알려 준다
        assertEquals(1, result.positionDiffs().size());
        var diff = result.positionDiffs().get(0);
        assertEquals("t1", diff.get("tableId"));
        assertEquals(500.0, ((Map<String, Object>) diff.get("ours")).get("posX"));
        assertEquals(900.0, ((Map<String, Object>) diff.get("theirs")).get("posY"));
    }

    @Test
    void 충돌을_풀어도_양쪽이_위치를_다르게_옮겼으면_위치_선택을_알려_준다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID"), col("c2", "NAME")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 500, 0, col("c1", "ID_OURS"), col("c2", "NAME")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 900, col("c1", "ID"), col("c2", "NAME_THEIRS")));

        var unresolved = ErdMerger.merge(base, ours, theirs, Map.of());
        assertEquals(1, unresolved.conflicts().size());
        assertTrue(unresolved.positionDiffs().isEmpty());   // 충돌이 풀리기 전에는 결과가 없다

        var resolved = ErdMerger.merge(base, ours, theirs, Map.of("t1", "THEIRS"));
        assertEquals(1, resolved.positionDiffs().size());
        assertEquals("t1", resolved.positionDiffs().get(0).get("tableId"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 두_커밋의_차이는_추가_삭제_수정_이동으로_나뉘어_나온다() {
        var parentT1 = table("t1", "A", 0, 0, col("c1", "ID"), col("c2", "NAME"));
        var parentT2 = table("t2", "B", 300, 0, col("c3", "ID"));
        var parentT3 = table("t3", "C", 600, 0, col("c4", "ID"));
        var from = graph(new ArrayList<>(), parentT1, parentT2, parentT3);

        var to = graph(new ArrayList<>(),
                table("t1", "A", 0, 0, col("c1", "ID"), col("c2", "NAME_NEW"), col("c5", "EMAIL")),   // 수정 (컬럼 변경 / 추가)
                table("t2", "B", 900, 0, col("c3", "ID")),                                              // 위치만 이동
                table("t4", "D", 0, 300, col("c6", "ID")));                                             // 추가 (t3 는 삭제)

        var changes = ErdMerger.diff(from, to);

        Map<String, String> states = new java.util.HashMap<>();
        changes.forEach((c) -> states.put(String.valueOf(c.get("id")), String.valueOf(c.get("state"))));
        assertEquals(Map.of("t1", "MODIFY", "t2", "MOVE", "t3", "DELETE", "t4", "ADD"), states);

        var modified = changes.stream().filter((c) -> "t1".equals(c.get("id"))).findFirst().orElseThrow();
        var fromItems = (List<Map<String, Object>>) ((Map<String, Object>) modified.get("fromView")).get("items");
        var toItems = (List<Map<String, Object>>) ((Map<String, Object>) modified.get("toView")).get("items");
        assertEquals(2, fromItems.size());
        assertEquals(3, toItems.size());

        var added = changes.stream().filter((c) -> "t4".equals(c.get("id"))).findFirst().orElseThrow();
        assertNull(added.get("fromView"));
        assertNotNull(added.get("toView"));
        assertNull(changes.stream().filter((c) -> "t3".equals(c.get("id"))).findFirst().orElseThrow().get("toView"));

        // 같은 커밋끼리는 차이가 없다
        assertTrue(ErdMerger.diff(from, from).isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void 주제영역을_양쪽이_다른_위치로_옮기면_어느_쪽을_따를지_알려_준다() {
        var base = graph(new ArrayList<>());
        var ours = graph(new ArrayList<>());
        var theirs = graph(new ArrayList<>());
        base.put("subjects", new ArrayList<>(List.of(subject("s1", "공통", 0, 0))));
        ours.put("subjects", new ArrayList<>(List.of(subject("s1", "공통", 100, 0))));      // 위치만
        theirs.put("subjects", new ArrayList<>(List.of(subject("s1", "공통", 0, 300))));    // 위치만

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());   // 위치는 충돌이 아니다
        assertEquals(1, result.subjectDiffs().size());
        var diff = result.subjectDiffs().get(0);
        assertEquals("s1", diff.get("subjectId"));
        assertEquals(100.0, ((Map<String, Object>) diff.get("ours")).get("posX"));
        assertEquals(300.0, ((Map<String, Object>) diff.get("theirs")).get("posY"));
        assertEquals(100.0, ((List<Map<String, Object>>) result.snapshot().get("subjects")).get(0).get("posX"));   // 결과는 ours

        // 한쪽만 옮겼으면 묻지 않고 옮긴 쪽을 따른다
        theirs.put("subjects", new ArrayList<>(List.of(subject("s1", "공통", 0, 0))));
        var oneSide = ErdMerger.merge(base, ours, theirs, Map.of());
        assertTrue(oneSide.subjectDiffs().isEmpty());
        assertEquals(100.0, ((List<Map<String, Object>>) oneSide.snapshot().get("subjects")).get(0).get("posX"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 주제영역의_이름을_양쪽이_다르게_바꾸면_충돌이고_고르거나_직접_정해서_풀_수_있다() {
        var base = graph(new ArrayList<>());
        var ours = graph(new ArrayList<>());
        var theirs = graph(new ArrayList<>());
        base.put("subjects", new ArrayList<>(List.of(subject("s1", "회원", 0, 0))));
        ours.put("subjects", new ArrayList<>(List.of(subject("s1", "회원(내 것)", 0, 0))));
        theirs.put("subjects", new ArrayList<>(List.of(subject("s1", "회원(상대 것)", 0, 0))));

        var unresolved = ErdMerger.merge(base, ours, theirs, Map.of());
        assertEquals(1, unresolved.conflicts().size());
        var conflict = unresolved.conflicts().get(0);
        assertEquals("SUBJECT", conflict.get("kind"));
        assertEquals("s1", conflict.get("id"));
        assertNotNull(conflict.get("oursView"));
        assertNotNull(conflict.get("oursData"));
        assertNull(unresolved.snapshot());

        var pickTheirs = ErdMerger.merge(base, ours, theirs, Map.of("s1", "THEIRS"));
        assertEquals("회원(상대 것)", ((List<Map<String, Object>>) pickTheirs.snapshot().get("subjects")).get(0).get("subjectNm"));

        var custom = new LinkedHashMap<String, Object>((Map<String, Object>) conflict.get("oursData"));
        custom.put("subjectNm", "회원/권한");
        custom.put("color", "#4a89dc");
        var merged = ErdMerger.merge(base, ours, theirs, Map.of("s1", custom));
        var subject = ((List<Map<String, Object>>) merged.snapshot().get("subjects")).get(0);
        assertEquals("회원/권한", subject.get("subjectNm"));
        assertEquals("#4a89dc", subject.get("color"));

        // 한쪽만 이름을 바꿨으면 충돌이 아니다
        theirs.put("subjects", new ArrayList<>(List.of(subject("s1", "회원", 0, 0))));
        var oneSide = ErdMerger.merge(base, ours, theirs, Map.of());
        assertTrue(oneSide.conflicts().isEmpty());
        assertEquals("회원(내 것)", ((List<Map<String, Object>>) oneSide.snapshot().get("subjects")).get(0).get("subjectNm"));
    }

    private static Map<String, Object> subject(String id, String name, double x, double y) {
        Map<String, Object> subject = new LinkedHashMap<>();
        subject.put("subjectId", id);
        subject.put("subjectNm", name);
        subject.put("color", "#8cc152");
        subject.put("posX", x);
        subject.put("posY", y);
        subject.put("width", 800.0);
        subject.put("height", 440.0);
        return subject;
    }

    @Test
    void 우리쪽은_그대로이고_상대쪽만_옮겼으면_상대쪽_위치를_가져온다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));
        var theirs = graph(new ArrayList<>(), table("t1", "A", 40, 60, col("c1", "ID")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertEquals(40.0, tables(result).get(0).get("posX"));
        assertEquals(60.0, tables(result).get(0).get("posY"));
        assertTrue(result.positionDiffs().isEmpty());   // 한쪽만 옮겼으면 묻지 않는다
    }

    @Test
    void 한쪽이_지운_테이블은_다른쪽이_안_건드렸으면_삭제된다() {
        var base = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")), table("t2", "B", 0, 0, col("c2", "ID")));
        var ours = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")));   // t2 삭제
        var theirs = graph(new ArrayList<>(), table("t1", "A", 0, 0, col("c1", "ID")), table("t2", "B", 0, 0, col("c2", "ID")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals(1, tables(result).size());
        assertNull(byId(tables(result), "tableId", "t2"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 한쪽은_지우고_한쪽은_고친_테이블은_충돌이다() {
        var base = graph(new ArrayList<>(), table("t2", "B", 0, 0, col("c2", "ID")));
        var ours = graph(new ArrayList<>());                                                   // 삭제
        var theirs = graph(new ArrayList<>(), table("t2", "B", 0, 0, col("c2", "ID_NEW")));   // 수정

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertEquals(1, result.conflicts().size());
        assertEquals("DELETE", result.conflicts().get(0).get("ours"));
        assertEquals("MODIFY", result.conflicts().get(0).get("theirs"));
        assertNull(result.conflicts().get(0).get("oursView"));   // 삭제한 쪽은 보여 줄 내용이 없다
        assertNotNull(result.conflicts().get(0).get("theirsView"));

        var keepTheirs = ErdMerger.merge(base, ours, theirs, Map.of("t2", "THEIRS"));
        assertEquals(1, tables(keepTheirs).size());
        var keepOurs = ErdMerger.merge(base, ours, theirs, Map.of("t2", "OURS"));
        assertEquals(0, tables(keepOurs).size());
    }

    @SuppressWarnings("unchecked")
    @Test
    void 관계는_양쪽이_다르게_바꾸면_충돌이고_한쪽만_바꾸면_합쳐진다() {
        var parent = table("p", "PARENT", 0, 0, col("pc", "ID"));
        var child = table("c", "CHILD", 0, 0, col("cc", "PARENT_ID"));
        var base = graph(new ArrayList<>(List.of(relation("r1", "p", "c", "pc", "cc", "1:N"))), parent, child);
        var ours = graph(new ArrayList<>(List.of(relation("r1", "p", "c", "pc", "cc", "1:1"))), parent, child);
        var theirsSame = graph(new ArrayList<>(List.of(relation("r1", "p", "c", "pc", "cc", "1:N"))), parent, child);
        var theirsDiff = graph(new ArrayList<>(List.of(relation("r1", "p", "c", "pc", "cc", "N:M"))), parent, child);

        var merged = ErdMerger.merge(base, ours, theirsSame, Map.of());
        assertTrue(merged.conflicts().isEmpty());
        assertEquals("1:1", ((List<Map<String, Object>>) merged.snapshot().get("relations")).get(0).get("cardinalityCd"));

        var conflict = ErdMerger.merge(base, ours, theirsDiff, Map.of());
        assertEquals(1, conflict.conflicts().size());
        assertEquals("RELATION", conflict.conflicts().get(0).get("kind"));
        assertEquals("PARENT → CHILD", conflict.conflicts().get(0).get("name"));

        var theirsView = (Map<String, Object>) conflict.conflicts().get(0).get("theirsView");
        var fields = (List<Map<String, Object>>) theirsView.get("fields");
        assertEquals("N:M", fields.stream().filter((f) -> "관계".equals(f.get("label"))).findFirst().orElseThrow().get("value"));
        var items = (List<Map<String, Object>>) theirsView.get("items");
        assertEquals("ID → PARENT_ID", items.get(0).get("text"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 관계가_가리키는_테이블이_사라지면_관계를_빼고_경고하며_FK_표시를_푼다() {
        var parent = table("p", "PARENT", 0, 0, col("pc", "ID"));
        Map<String, Object> fkCol = col("cc", "PARENT_ID");
        fkCol.put("fkYn", "Y");
        var child = table("c", "CHILD", 0, 0, fkCol);

        var base = graph(new ArrayList<>(), parent, child);
        // ours 는 관계를 새로 그렸고, theirs 는 부모 테이블을 지웠다 (ours 는 부모를 안 건드렸으므로 삭제가 합쳐진다)
        var ours = graph(new ArrayList<>(List.of(relation("r1", "p", "c", "pc", "cc", "1:N"))), parent, child);
        var theirs = graph(new ArrayList<>(), child);

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals(0, ((List<?>) result.snapshot().get("relations")).size());
        assertEquals(1, result.warnings().size());
        assertTrue(result.warnings().get(0).contains("PARENT → CHILD"));
        var mergedChild = byId(tables(result), "tableId", "c");
        assertEquals("N", ((List<Map<String, Object>>) mergedChild.get("columns")).get(0).get("fkYn"));
    }

    @Test
    void 양쪽이_같은_이름의_새_테이블을_만들면_경고한다() {
        var base = graph(new ArrayList<>());
        var ours = graph(new ArrayList<>(), table("t1", "NEW_TABLE_1", 0, 0, col("c1", "ID")));
        var theirs = graph(new ArrayList<>(), table("t2", "NEW_TABLE_1", 0, 0, col("c2", "ID")));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());

        assertTrue(result.conflicts().isEmpty());
        assertEquals(2, tables(result).size());
        assertFalse(result.warnings().isEmpty());
        assertTrue(result.warnings().get(0).contains("NEW_TABLE_1"));
    }

    @SuppressWarnings("unchecked")
    @Test
    void 주제영역은_충돌없이_우리쪽이_바꿨으면_우리쪽_아니면_상대쪽을_따른다() {
        Map<String, Object> s = new HashMap<>(Map.of("subjectId", "s1", "subjectNm", "주문", "color", "#97C459", "posX", 0, "posY", 0, "width", 800, "height", 400));
        Map<String, Object> sRenamed = new HashMap<>(s);
        sRenamed.put("subjectNm", "주문(변경)");

        var base = graph(new ArrayList<>());
        base.put("subjects", new ArrayList<>(List.of(s)));
        var ours = graph(new ArrayList<>());
        ours.put("subjects", new ArrayList<>(List.of(s)));
        var theirs = graph(new ArrayList<>());
        theirs.put("subjects", new ArrayList<>(List.of(sRenamed)));

        var result = ErdMerger.merge(base, ours, theirs, Map.of());
        assertEquals("주문(변경)", ((List<Map<String, Object>>) result.snapshot().get("subjects")).get(0).get("subjectNm"));
    }
}
